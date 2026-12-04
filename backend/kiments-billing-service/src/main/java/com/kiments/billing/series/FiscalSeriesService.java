package com.kiments.billing.series;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.AuditService;
import com.kiments.billing.company.Company;
import com.kiments.billing.company.CompanyService;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.sunat.config.SunatConfigService;
import com.kiments.billing.sunat.config.SunatEnvironment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class FiscalSeriesService {

    public static final String OWNER_SERVICE = "MS-04 Billing";
    private static final long MAX_CORRELATIVE = 99_999_999L;
    private static final Set<String> COMMERCIAL_MS03_TYPES = Set.of("NOTA", "NOTA_DE_VENTA", "COTIZACION", "COT");

    private final FiscalSeriesRepository repository;
    private final CompanyService companyService;
    private final SunatConfigService sunatConfigService;
    private final AuditService auditService;

    public FiscalSeriesService(FiscalSeriesRepository repository,
                               CompanyService companyService,
                               SunatConfigService sunatConfigService,
                               AuditService auditService) {
        this.repository = repository;
        this.companyService = companyService;
        this.sunatConfigService = sunatConfigService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<FiscalSeriesDtos.FiscalSeriesResponse> list(SunatEnvironment environment) {
        Company company = companyService.requirePrimaryEntity();
        List<FiscalSeries> rows = environment != null
                ? repository.findByCompanyIdAndEnvironmentOrderByDocumentTypeAscSeriesCodeAsc(company.getId(), environment)
                : repository.findByCompanyIdOrderByEnvironmentAscDocumentTypeAscSeriesCodeAsc(company.getId());
        return rows.stream().map(this::toResponse).toList();
    }

    @Transactional
    public FiscalSeriesDtos.FiscalSeriesResponse create(FiscalSeriesDtos.CreateFiscalSeriesRequest request, CurrentUser user) {
        Company company = companyService.requirePrimaryEntity();
        FiscalDocumentType docType = parseFiscalDocumentType(request.documentType());
        String cleanCode = request.seriesCode().trim().toUpperCase(Locale.ROOT);
        docType.validateSeriesCode(cleanCode);

        SunatEnvironment env = request.environment() != null
                ? request.environment()
                : sunatConfigService.getConfig().environment();

        if (repository.existsByCompanyIdAndEnvironmentAndDocumentTypeAndSeriesCode(
                company.getId(), env, docType, cleanCode)) {
            throw new ApiException(HttpStatus.CONFLICT, "FISCAL_SERIES_DUPLICATE",
                    "Ya existe la serie fiscal " + cleanCode + " para " + docType + " en ambiente " + env);
        }

        long initial = request.initialNumber() != null ? request.initialNumber() : 0L;
        boolean enabled = request.enabled() == null || request.enabled();
        boolean makeDefault = Boolean.TRUE.equals(request.isDefault());

        if (makeDefault && !enabled) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DEFAULT_SERIES_MUST_BE_ENABLED",
                    "Una serie predeterminada debe estar habilitada");
        }

        if (makeDefault) {
            clearExistingDefault(company.getId(), env, docType);
        }

        FiscalSeries entity = new FiscalSeries(
                UUID.randomUUID(),
                company,
                env,
                docType,
                cleanCode,
                initial,
                makeDefault,
                enabled
        );
        FiscalSeries saved = repository.save(entity);
        auditService.log("FiscalSeries", saved.getId(), "CREATE", user.userId().toString(),
                "Serie fiscal creada " + env + " " + docType + " [" + cleanCode + "] inicio=" + initial + " default=" + makeDefault);
        return toResponse(saved);
    }

    @Transactional
    public FiscalSeriesDtos.FiscalSeriesResponse update(UUID id, FiscalSeriesDtos.UpdateFiscalSeriesRequest request, CurrentUser user) {
        FiscalSeries series = repository.findByIdWithLock(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FISCAL_SERIES_NOT_FOUND", "Serie fiscal no encontrada"));

        if (request.expectedVersion() != null && !request.expectedVersion().equals(series.getVersion())) {
            throw new ApiException(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION",
                    "La serie fue modificada concurrentemente. Recargue e intente nuevamente.");
        }

        boolean used = series.getLastNumber() > 0;

        if (request.seriesCode() != null && !request.seriesCode().isBlank()) {
            String cleanCode = request.seriesCode().trim().toUpperCase(Locale.ROOT);
            series.getDocumentType().validateSeriesCode(cleanCode);
            if (used && !cleanCode.equals(series.getSeriesCode())) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SERIES_IMMUTABLE_ONCE_USED",
                        "No se puede cambiar el código de una serie fiscal que ya emitió comprobantes");
            }
            if (!cleanCode.equals(series.getSeriesCode())) {
                if (repository.existsByCompanyIdAndEnvironmentAndDocumentTypeAndSeriesCodeAndIdNot(
                        series.getCompany().getId(), series.getEnvironment(), series.getDocumentType(), cleanCode, id)) {
                    throw new ApiException(HttpStatus.CONFLICT, "FISCAL_SERIES_DUPLICATE",
                            "Ya existe otra serie con código " + cleanCode);
                }
                series.setSeriesCode(cleanCode);
            }
        }

        if (request.lastNumber() != null) {
            if (request.lastNumber() < series.getLastNumber()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "CORRELATIVE_CANNOT_DECREASE",
                        "No se permite retroceder el correlativo (" + series.getLastNumber() + " -> " + request.lastNumber() + ")");
            }
            series.setLastNumber(request.lastNumber());
        }

        if (request.enabled() != null) {
            series.setEnabled(request.enabled());
            if (!request.enabled()) {
                series.setDefault(false);
            }
        }

        if (request.isDefault() != null) {
            if (request.isDefault()) {
                if (!series.isEnabled()) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "DEFAULT_SERIES_MUST_BE_ENABLED",
                            "No se puede marcar como predeterminada una serie desactivada");
                }
                clearExistingDefault(series.getCompany().getId(), series.getEnvironment(), series.getDocumentType());
                series.setDefault(true);
            } else {
                series.setDefault(false);
            }
        }

        FiscalSeries saved = repository.save(series);
        auditService.log("FiscalSeries", saved.getId(), "UPDATE", user.userId().toString(),
                "Actualizada serie " + saved.getSeriesCode() + " last=" + saved.getLastNumber()
                        + " default=" + saved.isDefault() + " enabled=" + saved.isEnabled());
        return toResponse(saved);
    }

    @Transactional
    public FiscalSeriesDtos.FiscalSeriesResponse changeStatus(UUID id, boolean enabled, CurrentUser user) {
        FiscalSeries series = repository.findByIdWithLock(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FISCAL_SERIES_NOT_FOUND", "Serie fiscal no encontrada"));
        series.setEnabled(enabled);
        if (!enabled) {
            series.setDefault(false);
        }
        FiscalSeries saved = repository.save(series);
        auditService.log("FiscalSeries", saved.getId(), "CHANGE_STATUS", user.userId().toString(),
                "Serie " + saved.getSeriesCode() + " enabled=" + enabled);
        return toResponse(saved);
    }

    public record AllocatedCorrelative(
            FiscalSeries series,
            long correlativeNumber,
            String fullDocumentNumber
    ) {}

    /**
     * Reserva atómica del siguiente correlativo bajo bloqueo pesimista (FOR UPDATE).
     * Debe invocarse dentro de la transacción de preparación de emisión.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AllocatedCorrelative allocateNextCorrelative(
            UUID companyId, SunatEnvironment env, FiscalDocumentType docType, String requestedSeriesCode) {
        FiscalSeries series;
        if (requestedSeriesCode != null && !requestedSeriesCode.isBlank()) {
            String clean = requestedSeriesCode.trim().toUpperCase(Locale.ROOT);
            series = repository.findActiveByCodeWithLock(companyId, env, docType, clean)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FISCAL_SERIES_NOT_FOUND",
                            "No existe una serie activa '" + clean + "' para " + docType + " en ambiente " + env));
        } else {
            List<FiscalSeries> active = repository.findActiveForTypeWithLock(companyId, env, docType);
            if (active.isEmpty()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NO_ACTIVE_FISCAL_SERIES",
                        "No hay ninguna serie fiscal activa para " + docType + " en ambiente " + env);
            }
            if (active.size() > 1 && !active.get(0).isDefault()) {
                throw new ApiException(HttpStatus.CONFLICT, "AMBIGUOUS_ACTIVE_SERIES",
                        "Existen múltiples series activas para " + docType + " y ninguna está marcada como predeterminada");
            }
            series = active.get(0);
        }

        long next = series.getLastNumber() + 1;
        if (next > MAX_CORRELATIVE) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SERIES_CORRELATIVE_EXHAUSTED",
                    "La serie " + series.getSeriesCode() + " alcanzó el límite máximo de 8 dígitos (" + MAX_CORRELATIVE + ")");
        }

        series.setLastNumber(next);
        FiscalSeries saved = repository.saveAndFlush(series);
        String full = String.format("%s-%08d", saved.getSeriesCode(), next);
        return new AllocatedCorrelative(saved, next, full);
    }

    private void clearExistingDefault(UUID companyId, SunatEnvironment env, FiscalDocumentType docType) {
        repository.findByCompanyIdAndEnvironmentAndDocumentTypeAndIsDefaultTrueAndEnabledTrue(companyId, env, docType)
                .ifPresent(existing -> {
                    existing.setDefault(false);
                    repository.saveAndFlush(existing);
                });
    }

    private FiscalDocumentType parseFiscalDocumentType(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FISCAL_DOCUMENT_TYPE",
                    "El tipo de documento fiscal es obligatorio");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (COMMERCIAL_MS03_TYPES.contains(normalized)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMERCIAL_SERIES_MANAGED_BY_MS03",
                    "Las series comerciales (" + normalized + ") pertenecen exclusivamente a MS-03 Ventas y Clientes");
        }
        try {
            return FiscalDocumentType.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FISCAL_DOCUMENT_TYPE",
                    "Tipo de documento fiscal no soportado: " + raw);
        }
    }

    private FiscalSeriesDtos.FiscalSeriesResponse toResponse(FiscalSeries s) {
        boolean used = s.getLastNumber() > 0;
        List<String> editableFields = new ArrayList<>();
        editableFields.add("enabled");
        editableFields.add("isDefault");
        editableFields.add("lastNumber");
        if (!used) {
            editableFields.add("seriesCode");
        }
        return new FiscalSeriesDtos.FiscalSeriesResponse(
                s.getId(),
                s.getCompany().getId(),
                s.getEnvironment(),
                s.getDocumentType(),
                s.getDocumentType().getSunatCode(),
                s.getSeriesCode(),
                s.getLastNumber(),
                s.getLastNumber() + 1,
                s.isDefault(),
                s.isEnabled(),
                used,
                OWNER_SERVICE,
                editableFields,
                s.getCreatedAt(),
                s.getUpdatedAt(),
                s.getVersion()
        );
    }
}
