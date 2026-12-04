package com.kiments.salescustomers.numbering.service;

import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.numbering.domain.DocumentSeries;
import com.kiments.salescustomers.numbering.domain.SeriesDocumentType;
import com.kiments.salescustomers.numbering.dto.NumberingDtos;
import com.kiments.salescustomers.numbering.repository.DocumentSeriesRepository;
import com.kiments.salescustomers.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class NumberingService {

    public static final String OWNER_SERVICE = "MS-03 Sales & Customers";

    private static final Set<String> FISCAL_TYPES = Set.of(
            "BOLETA", "FACTURA", "NC_BOLETA", "NC_FACTURA",
            "NOTA_CREDITO_BOLETA", "NOTA_CREDITO_FACTURA", "GUIA", "GUIA_REMISION"
    );

    private final DocumentSeriesRepository repository;
    private final AuditService auditService;

    public NumberingService(DocumentSeriesRepository repository, AuditService auditService) {
        this.repository = repository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<NumberingDtos.SeriesResponse> list() {
        return repository.findAllByOrderByDocumentTypeAscSeriesCodeAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public NumberingDtos.SeriesResponse getById(UUID id) {
        DocumentSeries series = repository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SERIES_NOT_FOUND", "Serie no encontrada"));
        return toResponse(series);
    }

    @Transactional
    public NumberingDtos.SeriesResponse create(NumberingDtos.CreateSeries request, CurrentUser currentUser) {
        String docTypeRaw = request.documentType().trim().toUpperCase();

        if (FISCAL_TYPES.contains(docTypeRaw)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "FISCAL_SERIES_NOT_MANAGED",
                    "Este microservicio solo administra series comerciales internas (NOTA_DE_VENTA, COTIZACION). " +
                    "Las series y correlativos fiscales (" + docTypeRaw + ") pertenecen exclusivamente al servicio de Facturación Electrónica.");
        }

        SeriesDocumentType type = parseDocumentType(docTypeRaw);
        String cleanCode = request.seriesCode().trim().toUpperCase();

        if (repository.existsByDocumentTypeAndSeriesCode(type, cleanCode)) {
            throw new ApiException(HttpStatus.CONFLICT, "SERIES_CODE_DUPLICATE",
                    "Ya existe una serie registrada para el tipo " + type + " con el código " + cleanCode);
        }

        long initialNumber = request.initialNumber() != null ? request.initialNumber() : 0L;

        DocumentSeries series = new DocumentSeries(
                UUID.randomUUID(),
                type,
                cleanCode,
                initialNumber,
                request.enabled() != null ? request.enabled() : true
        );

        DocumentSeries saved = repository.save(series);
        auditService.log("DocumentSeries", saved.getId(), "CREATE", currentUser.userId().toString(),
                "Creada serie " + saved.getDocumentType() + " [" + saved.getSeriesCode() + "] inicio=" + initialNumber);

        return toResponse(saved);
    }

    @Transactional
    public NumberingDtos.SeriesResponse update(UUID id, NumberingDtos.UpdateSeries request, CurrentUser currentUser) {
        DocumentSeries series = repository.findByIdWithLock(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SERIES_NOT_FOUND", "Serie no encontrada"));

        boolean used = series.getLastNumber() > 0;

        if (request.seriesCode() != null && !request.seriesCode().isBlank()) {
            String cleanCode = request.seriesCode().trim().toUpperCase();
            if (used && !cleanCode.equals(series.getSeriesCode())) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SERIES_CODE_IMMUTABLE_ONCE_USED",
                        "Una serie que ya ha emitido documentos no puede cambiar su código identificador. Cree una nueva serie.");
            }

            if (!cleanCode.equals(series.getSeriesCode())) {
                if (repository.existsByDocumentTypeAndSeriesCodeAndIdNot(series.getDocumentType(), cleanCode, id)) {
                    throw new ApiException(HttpStatus.CONFLICT, "SERIES_CODE_DUPLICATE",
                            "Ya existe otra serie con el código " + cleanCode);
                }
                series.setSeriesCode(cleanCode);
            }
        }

        if (request.lastNumber() != null) {
            long newNumber = request.lastNumber();
            if (newNumber < series.getLastNumber()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "CORRELATIVE_CANNOT_DECREASE",
                        "No se permite retroceder el correlativo actual (" + series.getLastNumber() + " a " + newNumber + ") para evitar documentos duplicados.");
            }
            series.setLastNumber(newNumber);
        }

        if (request.enabled() != null) {
            series.setEnabled(request.enabled());
        }

        DocumentSeries updated = repository.save(series);
        auditService.log("DocumentSeries", updated.getId(), "UPDATE", currentUser.userId().toString(),
                "Actualizada serie " + updated.getSeriesCode() + " lastNumber=" + updated.getLastNumber());

        return toResponse(updated);
    }

    @Transactional
    public NumberingDtos.SeriesResponse changeStatus(UUID id, boolean enabled, CurrentUser currentUser) {
        DocumentSeries series = repository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SERIES_NOT_FOUND", "Serie no encontrada"));

        series.setEnabled(enabled);
        DocumentSeries saved = repository.save(series);
        auditService.log("DocumentSeries", saved.getId(), "CHANGE_STATUS", currentUser.userId().toString(), "Estado cambiado a " + enabled);
        return toResponse(saved);
    }

    /**
     * Asignación atómica de número correlativo mediante bloqueo pesimista a nivel de fila (PESSIMISTIC_WRITE).
     * Evita huecos concurrentes y garantiza números estrictamente ascendentes y únicos.
     */
    @Transactional
    public record GeneratedNumber(String seriesCode, long sequenceNumber, String fullDocumentNumber) {}

    @Transactional
    public GeneratedNumber nextCorrelative(SeriesDocumentType type, String requestedSeriesCode) {
        DocumentSeries series;
        if (requestedSeriesCode != null && !requestedSeriesCode.isBlank()) {
            series = repository.findBySeriesCodeWithLock(type, requestedSeriesCode.trim().toUpperCase())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SERIES_NOT_FOUND",
                            "No se encontró una serie activa con código " + requestedSeriesCode + " para " + type));
        } else {
            List<DocumentSeries> activeSeries = repository.findActiveWithLock(type);
            if (activeSeries.isEmpty()) {
                throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "NO_ACTIVE_SERIES_AVAILABLE",
                        "No existe ninguna serie activa configurada para emitir documentos de tipo " + type);
            }
            series = activeSeries.get(0);
        }

        long nextNum = series.getLastNumber() + 1;
        series.setLastNumber(nextNum);
        repository.save(series);

        String formatted = String.format("%s-%08d", series.getSeriesCode(), nextNum);
        return new GeneratedNumber(series.getSeriesCode(), nextNum, formatted);
    }

    private SeriesDocumentType parseDocumentType(String raw) {
        if ("NOTA".equalsIgnoreCase(raw) || "NOTA_DE_VENTA".equalsIgnoreCase(raw)) {
            return SeriesDocumentType.NOTA_DE_VENTA;
        }
        if ("COTIZACION".equalsIgnoreCase(raw) || "COT".equalsIgnoreCase(raw)) {
            return SeriesDocumentType.COTIZACION;
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DOCUMENT_TYPE",
                "Tipo de documento comercial no válido: " + raw + ". Solo se admiten NOTA_DE_VENTA o COTIZACION");
    }

    private NumberingDtos.SeriesResponse toResponse(DocumentSeries series) {
        boolean used = series.getLastNumber() > 0;
        List<String> editableFields = new ArrayList<>();
        editableFields.add("enabled");
        if (!used) {
            editableFields.add("seriesCode");
            editableFields.add("lastNumber");
        } else {
            editableFields.add("lastNumber"); // Puede avanzar, no retroceder
        }

        return new NumberingDtos.SeriesResponse(
                series.getId(),
                series.getDocumentType().name(),
                series.getSeriesCode(),
                series.getLastNumber(),
                series.getLastNumber() + 1,
                series.isEnabled(),
                used,
                OWNER_SERVICE,
                editableFields,
                series.getCreatedAt(),
                series.getUpdatedAt(),
                series.getVersion()
        );
    }
}
