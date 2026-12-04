package com.kiments.billing.company;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.AuditService;
import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.crypto.StorageService;
import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class CompanyService {

    private static final Set<String> VALID_RUC_PREFIXES = Set.of("10", "15", "16", "17", "20");

    private final CompanyRepository companyRepository;
    private final BranchFiscalSettingRepository branchSettingRepository;
    private final StorageService storageService;
    private final AuditService auditService;
    private final BranchSecurityService branchSecurity;
    private final long maxLogoSizeBytes;

    public CompanyService(CompanyRepository companyRepository,
                          BranchFiscalSettingRepository branchSettingRepository,
                          StorageService storageService,
                          AuditService auditService,
                          BranchSecurityService branchSecurity,
                          BillingProperties properties) {
        this.companyRepository = companyRepository;
        this.branchSettingRepository = branchSettingRepository;
        this.storageService = storageService;
        this.auditService = auditService;
        this.branchSecurity = branchSecurity;
        this.maxLogoSizeBytes = properties.storage() != null && properties.storage().maxLogoSizeBytes() > 0
                ? properties.storage().maxLogoSizeBytes()
                : 1_572_864L;
    }

    @Transactional(readOnly = true)
    public CompanyDtos.CompanyResponse getPrimaryCompany() {
        Company company = requirePrimaryEntity();
        return toResponse(company);
    }

    @Transactional
    public CompanyDtos.CompanyResponse createPrimaryCompany(CompanyDtos.CreateCompanyRequest request, CurrentUser user) {
        if (companyRepository.findPrimary().isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "COMPANY_ALREADY_EXISTS",
                    "Ya existe una empresa principal registrada. Utilice PATCH /api/v1/company para actualizarla.");
        }

        String ruc = validateRuc(request.ruc());
        String businessName = validateCompanyName("businessName", request.businessName());
        String tradeName = validateCompanyName("tradeName", request.tradeName());
        String legalName = request.legalName() != null && !request.legalName().isBlank()
                ? validateCompanyName("legalName", request.legalName())
                : tradeName;

        Company company = new Company(
                UUID.randomUUID(),
                ruc,
                businessName,
                legalName,
                tradeName,
                request.email().trim().toLowerCase(Locale.ROOT),
                request.phone().trim(),
                request.address().trim(),
                request.department().trim(),
                request.province().trim(),
                request.district().trim(),
                request.ubigeo().trim(),
                request.establishment().trim(),
                Boolean.TRUE.equals(request.electronicEnabled()),
                user.userId().toString()
        );

        Company saved = companyRepository.saveAndFlush(company);
        auditService.log("Company", saved.getId(), "CREATE_PRIMARY", user.userId().toString(),
                "Empresa principal creada con RUC " + saved.getRuc());
        return toResponse(saved);
    }

    @Transactional
    public CompanyDtos.CompanyResponse updatePrimaryCompany(CompanyDtos.UpdateCompanyRequest request, CurrentUser user) {
        Company company = requirePrimaryEntity();

        if (request.expectedVersion() != null && !request.expectedVersion().equals(company.getVersion())) {
            throw new ApiException(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION",
                    "La empresa fue actualizada por otro usuario. Recargue los datos antes de guardar.");
        }

        if (request.ruc() != null) {
            company.setRuc(validateRuc(request.ruc()));
        }
        if (request.businessName() != null) {
            company.setBusinessName(validateCompanyName("businessName", request.businessName()));
        }
        if (request.legalName() != null) {
            company.setLegalName(request.legalName().isBlank() ? null : validateCompanyName("legalName", request.legalName()));
        }
        if (request.tradeName() != null) {
            company.setTradeName(validateCompanyName("tradeName", request.tradeName()));
        }
        if (request.email() != null) {
            company.setEmail(request.email().trim().toLowerCase(Locale.ROOT));
        }
        if (request.phone() != null) {
            company.setPhone(request.phone().trim());
        }
        if (request.address() != null) {
            company.setFiscalAddress(requireNonBlank("address", request.address()));
        }
        if (request.department() != null) {
            company.setDepartment(requireNonBlank("department", request.department()));
        }
        if (request.province() != null) {
            company.setProvince(requireNonBlank("province", request.province()));
        }
        if (request.district() != null) {
            company.setDistrict(requireNonBlank("district", request.district()));
        }
        if (request.ubigeo() != null) {
            company.setUbigeo(request.ubigeo().trim());
        }
        if (request.establishment() != null) {
            company.setEstablishmentCode(request.establishment().trim());
        }
        if (request.electronicEnabled() != null) {
            company.setElectronicEnabled(request.electronicEnabled());
        }
        if (Boolean.TRUE.equals(request.removeLogo()) && company.getLogoStorageKey() != null) {
            deleteAfterCommit(company.getLogoStorageKey());
            company.setLogoStorageKey(null);
            company.setLogoContentType(null);
            company.setLogoChecksumSha256(null);
        }

        company.setUpdatedBy(user.userId().toString());
        Company saved = companyRepository.saveAndFlush(company);
        auditService.log("Company", saved.getId(), "UPDATE_PRIMARY", user.userId().toString(),
                "Actualizada empresa RUC " + saved.getRuc() + ", electronicEnabled=" + saved.isElectronicEnabled());
        return toResponse(saved);
    }

    @Transactional
    public CompanyDtos.CompanyResponse uploadLogo(MultipartFile file, CurrentUser user) {
        Company company = requirePrimaryEntity();
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_LOGO_FILE", "Debe adjuntar un archivo de imagen");
        }
        if (file.getSize() > maxLogoSizeBytes) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "LOGO_TOO_LARGE",
                    "El logo excede el tamaño máximo permitido de " + maxLogoSizeBytes + " bytes");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LOGO_READ_FAILED", "No se pudo leer el archivo del logo");
        }

        String detectedContentType = detectImageMimeType(bytes);
        String extension = switch (detectedContentType) {
            case "image/png" -> "png";
            case "image/jpeg" -> "jpg";
            case "image/webp" -> "webp";
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_LOGO_FORMAT",
                    "Solo se admiten logos en formato PNG, JPEG o WebP");
        };

        String key = "company/" + company.getId() + "/logo-" + UUID.randomUUID() + "." + extension;
        StorageService.StoredObject stored = storageService.store(key, bytes);
        String oldLogo=company.getLogoStorageKey();
        deleteAfterCommit(oldLogo);

        company.setLogoStorageKey(stored.storageKey());
        company.setLogoContentType(detectedContentType);
        company.setLogoChecksumSha256(stored.sha256());
        company.setUpdatedBy(user.userId().toString());

        Company saved = companyRepository.saveAndFlush(company);
        auditService.log("Company", saved.getId(), "UPLOAD_LOGO", user.userId().toString(),
                "Logo actualizado sha256=" + stored.sha256());
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public LogoContent getLogoContent() {
        Company company = requirePrimaryEntity();
        if (company.getLogoStorageKey() == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "LOGO_NOT_FOUND", "La empresa no tiene logo configurado");
        }
        return new LogoContent(storageService.read(company.getLogoStorageKey()), company.getLogoContentType());
    }

    @Transactional
    public CompanyDtos.CompanyResponse removeLogo(CurrentUser user){
        Company company=requirePrimaryEntity();String old=company.getLogoStorageKey();
        company.setLogoStorageKey(null);company.setLogoContentType(null);company.setLogoChecksumSha256(null);company.setUpdatedBy(user.userId().toString());
        Company saved=companyRepository.saveAndFlush(company);deleteAfterCommit(old);
        auditService.log("Company",saved.getId(),"REMOVE_LOGO",user.userId().toString(),"Logo retirado");return toResponse(saved);
    }
    private void deleteAfterCommit(String key){
        if(key==null)return;
        if(org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive())org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization(){@Override public void afterCommit(){storageService.deleteIfExists(key);}});
        else storageService.deleteIfExists(key);
    }

    public record LogoContent(byte[] bytes, String contentType) {}

    @Transactional(readOnly = true)
    public CompanyDtos.BranchFiscalSettingResponse getBranchFiscalSetting(UUID branchId) {
        branchSecurity.enforceBranchAccess(branchId);
        BranchFiscalSetting setting = branchSettingRepository.findByBranchId(branchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BRANCH_FISCAL_SETTING_NOT_FOUND",
                        "La sucursal " + branchId + " no tiene asignación fiscal configurada en MS-04"));
        return toBranchResponse(setting);
    }

    @Transactional
    public CompanyDtos.BranchFiscalSettingResponse upsertBranchFiscalSetting(
            UUID branchId, CompanyDtos.UpsertBranchFiscalSettingRequest request, CurrentUser user) {
        Company company = requirePrimaryEntity();
        BranchFiscalSetting setting = branchSettingRepository.findByBranchId(branchId)
                .orElseGet(() -> new BranchFiscalSetting(
                        UUID.randomUUID(),
                        branchId,
                        company,
                        request.sunatEstablishmentCode().trim(),
                        normalizeOptional(request.fiscalAddress()),
                        normalizeOptional(request.ubigeo()),
                        request.billingEnabled(),
                        user.userId().toString()
                ));

        setting.setCompany(company);
        setting.setSunatEstablishmentCode(request.sunatEstablishmentCode().trim());
        setting.setFiscalAddress(normalizeOptional(request.fiscalAddress()));
        setting.setUbigeo(normalizeOptional(request.ubigeo()));
        setting.setBillingEnabled(request.billingEnabled());
        setting.setUpdatedBy(user.userId().toString());

        BranchFiscalSetting saved = branchSettingRepository.save(setting);
        auditService.log("BranchFiscalSetting", saved.getId(), "UPSERT", user.userId().toString(),
                "branchId=" + branchId + ", sunatEst=" + saved.getSunatEstablishmentCode() + ", enabled=" + saved.isBillingEnabled());
        return toBranchResponse(saved);
    }

    public Company requirePrimaryEntity() {
        return companyRepository.findPrimary()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "COMPANY_NOT_CONFIGURED",
                        "No se ha configurado la empresa emisora principal en MS-04"));
    }

    private String validateRuc(String raw) {
        String clean = raw != null ? raw.trim() : "";
        if (!clean.matches("^\\d{11}$")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RUC", "El RUC debe tener 11 dígitos numéricos");
        }
        String prefix = clean.substring(0, 2);
        if (!VALID_RUC_PREFIXES.contains(prefix)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RUC_PREFIX",
                    "El RUC debe iniciar con un prefijo SUNAT válido (10, 15, 16, 17 o 20)");
        }
        return clean;
    }

    private String validateCompanyName(String fieldName, String raw) {
        String clean = requireNonBlank(fieldName, raw);
        if (clean.matches("^\\d{11}$")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RUC_IN_NAME_FIELD",
                    "No se permite registrar un número de RUC en el campo " + fieldName);
        }
        return clean;
    }

    private String requireNonBlank(String field, String value) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_" + field.toUpperCase(Locale.ROOT),
                    "El campo " + field + " no puede estar vacío");
        }
        return value.trim();
    }

    private String normalizeOptional(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }

    private String detectImageMimeType(byte[] b) {
        if (b.length >= 8
                && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "image/png";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 12
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return "unknown";
    }

    private CompanyDtos.CompanyResponse toResponse(Company c) {
        return new CompanyDtos.CompanyResponse(
                c.getId(),
                c.getRuc(),
                c.getBusinessName(),
                c.getLegalName(),
                c.getTradeName(),
                c.getEmail(),
                c.getPhone(),
                c.getFiscalAddress(),
                c.getDepartment(),
                c.getProvince(),
                c.getDistrict(),
                c.getUbigeo(),
                c.getEstablishmentCode(),
                c.isElectronicEnabled(),
                c.getLogoStorageKey() != null,
                c.getLogoContentType(),
                c.getLogoChecksumSha256(),
                c.getCreatedAt(),
                c.getUpdatedAt(),
                c.getVersion()
        );
    }

    private CompanyDtos.BranchFiscalSettingResponse toBranchResponse(BranchFiscalSetting s) {
        Company c = s.getCompany();
        String address = s.getFiscalAddress() != null ? s.getFiscalAddress() : c.getFiscalAddress();
        String ubigeo = s.getUbigeo() != null ? s.getUbigeo() : c.getUbigeo();
        return new CompanyDtos.BranchFiscalSettingResponse(
                s.getId(),
                s.getBranchId(),
                c.getId(),
                c.getRuc(),
                c.getBusinessName(),
                s.getSunatEstablishmentCode(),
                address,
                ubigeo,
                s.isBillingEnabled(),
                s.getCreatedAt(),
                s.getUpdatedAt(),
                s.getVersion()
        );
    }
}
