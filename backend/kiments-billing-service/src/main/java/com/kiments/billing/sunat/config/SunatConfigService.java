package com.kiments.billing.sunat.config;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.AuditService;
import com.kiments.billing.company.Company;
import com.kiments.billing.company.CompanyService;
import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.crypto.SecretEncryptionService;
import com.kiments.billing.crypto.StorageService;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.sunat.client.SunatGatewayPort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class SunatConfigService {

    private static final Set<String> ALLOWED_SUNAT_HOSTS = Set.of(
            "e-beta.sunat.gob.pe",
            "e-factura.sunat.gob.pe",
            "api-seguridad.sunat.gob.pe",
            "api-cpe.sunat.gob.pe"
    );

    private static final List<String> CAPABILITY_NOTES = List.of(
            "SEE del Contribuyente (SOAP billService) usa Usuario SOL + Clave SOL vía WS-Security UsernameToken y certificado .pfx/.p12.",
            "clientId, clientSecret, tokenUrl y cpeUrl corresponden a APIs REST OAuth2 (ej. GRE); no se fuerzan en emisión SOAP de Factura/Boleta.",
            "SUNAT no publica servicio billConsultService en ambiente BETA; la consulta de CDR por getStatusCdr aplica solo en PRODUCCION."
    );

    private final SunatConfigRepository configRepository;
    private final DigitalCertificateRepository certificateRepository;
    private final CompanyService companyService;
    private final SecretEncryptionService encryptionService;
    private final StorageService storageService;
    private final CertificateValidator certificateValidator;
    private final AuditService auditService;
    private final SunatGatewayPort sunatGateway;
    private final SunatConfigReadTxHelper readTxHelper;
    private final BillingProperties properties;

    public SunatConfigService(SunatConfigRepository configRepository,
                              DigitalCertificateRepository certificateRepository,
                              CompanyService companyService,
                              SecretEncryptionService encryptionService,
                              StorageService storageService,
                              CertificateValidator certificateValidator,
                              AuditService auditService,
                              SunatGatewayPort sunatGateway,
                              SunatConfigReadTxHelper readTxHelper,
                              BillingProperties properties) {
        this.configRepository = configRepository;
        this.certificateRepository = certificateRepository;
        this.companyService = companyService;
        this.encryptionService = encryptionService;
        this.storageService = storageService;
        this.certificateValidator = certificateValidator;
        this.auditService = auditService;
        this.sunatGateway = sunatGateway;
        this.readTxHelper = readTxHelper;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public SunatConfigDtos.SunatConfigResponse getConfig() {
        Company company = companyService.requirePrimaryEntity();
        SunatConfig config = configRepository.findByCompanyId(company.getId())
                .orElseGet(() -> defaultTransientConfig(company));
        DigitalCertificate activeCert = certificateRepository.findByCompanyIdAndActiveTrue(company.getId()).orElse(null);
        return toResponse(config, activeCert);
    }

    @Transactional
    public SunatConfigDtos.SunatConfigResponse upsertConfig(SunatConfigDtos.UpdateSunatConfigRequest request, CurrentUser user) {
        Company company = companyService.requirePrimaryEntity();
        SunatConfig config = configRepository.findByCompanyId(company.getId())
                .orElseGet(() -> new SunatConfig(UUID.randomUUID(), company, user.userId().toString()));

        if (request.expectedVersion() != null && config.getVersion() > 0
                && !request.expectedVersion().equals(config.getVersion())) {
            throw new ApiException(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION",
                    "La configuración SUNAT fue modificada por otro administrador");
        }

        SunatEnvironment previousEnv = config.getEnvironment();

        if (request.environment() != null) {
            config.setEnvironment(request.environment());
        }
        if (request.integrationMode() != null) {
            config.setIntegrationMode(request.integrationMode());
        }
        if (request.enabled() != null) {
            config.setEnabled(request.enabled());
        }
        if (request.solUser() != null) {
            config.setSolUser(request.solUser().isBlank() ? null : request.solUser().trim());
        }
        if (Boolean.TRUE.equals(request.clearSolPassword())) {
            config.setSolPasswordEncrypted(null);
        } else if (request.solPassword() != null && !request.solPassword().isBlank()) {
            config.setSolPasswordEncrypted(encryptionService.encrypt(request.solPassword()));
        }

        if (request.igvRate() != null) {
            config.setIgvRate(request.igvRate());
        }
        if (request.boletaDispatchMode() != null) {
            config.setBoletaDispatchMode(request.boletaDispatchMode());
        }
        if (request.billUrl() != null) {
            config.setBillUrl(validateAllowedSunatUrl("billUrl", request.billUrl()));
        }
        if (request.consultUrl() != null) {
            config.setConsultUrl(validateAllowedSunatUrl("consultUrl", request.consultUrl()));
        }
        if (request.clientId() != null) {
            config.setClientId(request.clientId().isBlank() ? null : request.clientId().trim());
        }
        if (Boolean.TRUE.equals(request.clearClientSecret())) {
            config.setClientSecretEncrypted(null);
        } else if (request.clientSecret() != null && !request.clientSecret().isBlank()) {
            config.setClientSecretEncrypted(encryptionService.encrypt(request.clientSecret()));
        }
        if (request.tokenUrl() != null) {
            config.setTokenUrl(validateAllowedSunatUrl("tokenUrl", request.tokenUrl()));
        }
        if (request.cpeUrl() != null) {
            config.setCpeUrl(validateAllowedSunatUrl("cpeUrl", request.cpeUrl()));
        }

        DigitalCertificate activeCert = certificateRepository.findByCompanyIdAndActiveTrue(company.getId()).orElse(null);

        if (config.getEnvironment() == SunatEnvironment.PRODUCCION) {
            validateProductionActivation(user, company, config, activeCert);
            if (previousEnv != SunatEnvironment.PRODUCCION) {
                config.setProductionActivatedAt(Instant.now());
                config.setProductionActivatedBy(user.userId().toString());
            }
        }

        config.setUpdatedBy(user.userId().toString());
        SunatConfig saved = configRepository.save(config);
        auditService.log("SunatConfig", saved.getId(), "UPSERT_CONFIG", user.userId().toString(),
                "env=" + saved.getEnvironment() + ", mode=" + saved.getIntegrationMode() + ", enabled=" + saved.isEnabled());

        return toResponse(saved, activeCert);
    }

    @Transactional
    public SunatConfigDtos.CertificateMetadataResponse uploadCertificate(
            MultipartFile file, String password, CurrentUser user) {
        Company company = companyService.requirePrimaryEntity();
        long maxSize = properties.storage() != null && properties.storage().maxCertificateSizeBytes() > 0
                ? properties.storage().maxCertificateSizeBytes()
                : 5_242_880L;

        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_CERTIFICATE_FILE", "Debe adjuntar un archivo .pfx o .p12");
        }
        if (file.getSize() > maxSize) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "CERTIFICATE_TOO_LARGE",
                    "El certificado excede el máximo de " + maxSize + " bytes");
        }

        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "certificado.pfx";
        String lowerName = originalName.toLowerCase();
        if (!lowerName.endsWith(".pfx") && !lowerName.endsWith(".p12")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CERTIFICATE_EXTENSION",
                    "Solo se admiten archivos .pfx o .p12");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CERTIFICATE_READ_ERROR", "No se pudo leer el archivo del certificado");
        }

        CertificateValidator.ValidatedCertificate validated =
                certificateValidator.validateAndLoad(bytes, password, company.getRuc());

        SunatConfig currentConfig = configRepository.findByCompanyId(company.getId()).orElse(null);
        if (currentConfig != null && currentConfig.getEnvironment() == SunatEnvironment.PRODUCCION
                && !validated.rucMatchedOrUnspecified()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CERTIFICATE_RUC_MISMATCH",
                    "El certificado indica RUC " + validated.detectedRuc() + " distinto al RUC emisor " + company.getRuc());
        }

        String encryptedPass = encryptionService.encrypt(password);
        String storageKey = "certificates/" + company.getId() + "/" + UUID.randomUUID() + ".p12";
        StorageService.StoredObject stored = storageService.store(storageKey, bytes);

        certificateRepository.findByCompanyIdAndActiveTrue(company.getId()).ifPresent(prev -> {
            prev.setActive(false);
            certificateRepository.save(prev);
        });

        DigitalCertificate entity = new DigitalCertificate(
                UUID.randomUUID(),
                company,
                validated.alias(),
                sanitizeFilename(originalName),
                stored.storageKey(),
                encryptedPass,
                stored.sha256(),
                validated.serialNumber(),
                validated.subjectDn(),
                validated.issuerDn(),
                validated.validFrom(),
                validated.validUntil(),
                true,
                user.userId().toString()
        );

        DigitalCertificate saved = certificateRepository.save(entity);
        auditService.log("DigitalCertificate", saved.getId(), "UPLOAD_AND_ACTIVATE", user.userId().toString(),
                "Certificado activado serial=" + saved.getSerialNumber() + " sha256=" + saved.getSha256Checksum());
        return toCertResponse(saved);
    }

    public SunatConfigDtos.SunatConfigTestResponse testConfig(SunatConfigDtos.SunatConfigTestRequest request) {
        var snapshot = readTxHelper.loadSnapshot();
        Company company = snapshot.company();
        SunatConfig config = snapshot.config() != null ? snapshot.config() : defaultTransientConfig(company);
        DigitalCertificate cert = snapshot.activeCert();

        List<SunatConfigDtos.TestCheckItem> checks = new ArrayList<>();
        checks.add(new SunatConfigDtos.TestCheckItem(
                "Empresa emisora", true, "RUC " + company.getRuc() + " - " + company.getBusinessName()));

        boolean hasCreds = config.getSolUser() != null && !config.getSolUser().isBlank()
                && config.getSolPasswordEncrypted() != null;
        checks.add(new SunatConfigDtos.TestCheckItem(
                "Credenciales SOL", hasCreds,
                hasCreds ? "Usuario SOL y clave cifrada presentes" : "Falta usuario SOL o clave SOL"));

        boolean hasValidCert = cert != null && cert.getValidUntil().isAfter(Instant.now());
        checks.add(new SunatConfigDtos.TestCheckItem(
                "Certificado digital vigente", hasValidCert,
                hasValidCert ? "Vigente hasta " + cert.getValidUntil() : "Sin certificado activo vigente"));

        boolean cryptoReady = encryptionService.isConfigured();
        checks.add(new SunatConfigDtos.TestCheckItem(
                "Clave maestra de cifrado", cryptoReady,
                cryptoReady ? "AES-256-GCM configurado" : "Falta BILLING_CRYPTO_MASTER_KEY"));

        boolean localValid = hasValidCert && cryptoReady && (config.getIntegrationMode() == IntegrationMode.SIMULADO || hasCreds);

        Boolean remoteOk = null;
        if (request != null && request.checkRemoteConnectivity()) {
            if (config.getIntegrationMode() == IntegrationMode.SIMULADO) {
                checks.add(new SunatConfigDtos.TestCheckItem(
                        "Conectividad externa", false, "Modo SIMULADO activo: no se realiza conexión externa a SUNAT"));
                remoteOk = false;
            } else {
                String targetUrl = resolveEffectiveBillUrl(config);
                remoteOk = sunatGateway.checkWsdlReachability(targetUrl);
                checks.add(new SunatConfigDtos.TestCheckItem(
                        "Conectividad WSDL SUNAT (" + config.getEnvironment() + ")",
                        remoteOk,
                        remoteOk ? "Endpoint alcanzable sin enviar comprobantes ficticios: " + targetUrl
                                : "No se pudo alcanzar el endpoint WSDL: " + targetUrl));
            }
        }

        String summary = localValid
                ? "Configuración local válida (" + config.getEnvironment() + " / " + config.getIntegrationMode() + ")"
                : "Configuración local incompleta para firma o envío REAL";
        return new SunatConfigDtos.SunatConfigTestResponse(
                config.getEnvironment(), config.getIntegrationMode(), localValid, remoteOk, summary, checks);
    }

    public SunatConfig requireActiveSunatConfig(Company company) {
        return configRepository.findByCompanyId(company.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SUNAT_CONFIG_MISSING",
                        "La configuración SUNAT aún no ha sido guardada para la empresa"));
    }

    public String resolveEffectiveBillUrl(SunatConfig config) {
        return resolveBillUrlForEnvironment(config.getEnvironment());
    }

    public String resolveBillUrlForEnvironment(SunatEnvironment env) {
        if (env == SunatEnvironment.PRODUCCION) {
            return properties.sunat().prodBillUrl();
        }
        return properties.sunat().betaBillUrl();
    }

    public String resolveEffectiveConsultUrl(SunatConfig config) {
        return resolveConsultUrlForEnvironment(config.getEnvironment());
    }

    public String resolveConsultUrlForEnvironment(SunatEnvironment env) {
        if (env == SunatEnvironment.PRODUCCION) {
            return properties.sunat().prodConsultUrl();
        }
        return null;
    }

    private void validateProductionActivation(CurrentUser user, Company company, SunatConfig config, DigitalCertificate activeCert) {
        if (!user.isAdmin() && !user.hasPermission("SUNAT_PRODUCTION_ENABLE")) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PRODUCTION_PERMISSION_REQUIRED",
                    "Se requiere permiso administrativo para habilitar ambiente PRODUCCION");
        }
        if (properties.sunat() == null || !properties.sunat().productionDeploymentAllowed()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PRODUCTION_DEPLOYMENT_DISABLED",
                    "El despliegue tiene deshabilitado el ambiente PRODUCCION (SUNAT_PRODUCTION_DEPLOYMENT_ALLOWED=false)");
        }
        if (!company.isElectronicEnabled()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPANY_ELECTRONIC_DISABLED",
                    "Debe habilitar la facturación electrónica de la empresa antes de pasar a PRODUCCION");
        }
        if (config.getIntegrationMode() != IntegrationMode.REAL) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PRODUCTION_REQUIRES_REAL_MODE",
                    "El ambiente PRODUCCION no permite modo SIMULADO; debe configurarse en modo REAL");
        }
        if (config.getSolUser() == null || config.getSolUser().isBlank() || config.getSolPasswordEncrypted() == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SOL_CREDENTIALS_REQUIRED_FOR_PROD",
                    "Se requieren usuario y clave SOL configurados para activar PRODUCCION");
        }
        if (activeCert == null || !activeCert.getValidUntil().isAfter(Instant.now())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALID_CERTIFICATE_REQUIRED_FOR_PROD",
                    "Se requiere un certificado digital activo y vigente para activar PRODUCCION");
        }
    }

    private String validateAllowedSunatUrl(String field, String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        URI uri;
        try {
            uri = URI.create(raw.trim());
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SUNAT_URL",
                    "URL inválida en el campo " + field);
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INSECURE_SUNAT_URL",
                    "La URL " + field + " debe usar HTTPS sin credenciales embebidas");
        }
        String host = uri.getHost().toLowerCase();
        if (!ALLOWED_SUNAT_HOSTS.contains(host)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNTRUSTED_SUNAT_HOST",
                    "Host no permitido para " + field + ": solo se permiten dominios oficiales de SUNAT (" + ALLOWED_SUNAT_HOSTS + ")");
        }
        return uri.toString();
    }

    private String sanitizeFilename(String name) {
        return name.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private SunatConfig defaultTransientConfig(Company company) {
        SunatConfig cfg = new SunatConfig(UUID.randomUUID(), company, "SYSTEM");
        cfg.setEnvironment(SunatEnvironment.BETA);
        cfg.setIntegrationMode(IntegrationMode.SIMULADO);
        cfg.setEnabled(false);
        return cfg;
    }

    private SunatConfigDtos.SunatConfigResponse toResponse(SunatConfig cfg, DigitalCertificate cert) {
        return new SunatConfigDtos.SunatConfigResponse(
                cfg.getId(),
                cfg.getCompany().getId(),
                cfg.getEnvironment(),
                cfg.getIntegrationMode(),
                cfg.isEnabled(),
                cfg.getSolUser(),
                cfg.getSolPasswordEncrypted() != null && !cfg.getSolPasswordEncrypted().isBlank(),
                cfg.getIgvRate(),
                cfg.getBoletaDispatchMode(),
                resolveEffectiveBillUrl(cfg),
                resolveEffectiveConsultUrl(cfg),
                cfg.getBillUrl(),
                cfg.getConsultUrl(),
                cfg.getClientId(),
                cfg.getClientSecretEncrypted() != null && !cfg.getClientSecretEncrypted().isBlank(),
                cfg.getTokenUrl(),
                cfg.getCpeUrl(),
                properties.sunat() != null && properties.sunat().productionDeploymentAllowed(),
                cert != null,
                cert != null ? toCertResponse(cert) : null,
                CAPABILITY_NOTES,
                cfg.getProductionActivatedAt(),
                cfg.getProductionActivatedBy(),
                cfg.getCreatedAt(),
                cfg.getUpdatedAt(),
                cfg.getVersion()
        );
    }

    private SunatConfigDtos.CertificateMetadataResponse toCertResponse(DigitalCertificate c) {
        return new SunatConfigDtos.CertificateMetadataResponse(
                c.getId(),
                c.getAlias(),
                c.getOriginalFilename(),
                c.getSha256Checksum(),
                c.getSerialNumber(),
                c.getSubjectDn(),
                c.getIssuerDn(),
                c.getValidFrom(),
                c.getValidUntil(),
                c.isActive(),
                c.getUploadedAt(),
                c.getUploadedBy()
        );
    }
}
