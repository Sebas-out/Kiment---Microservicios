package com.kiments.salescustomers.quotations.controller;

import com.kiments.salescustomers.quotations.domain.QuotationStatus;
import com.kiments.salescustomers.quotations.dto.QuotationDtos;
import com.kiments.salescustomers.quotations.service.QuotationService;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.security.CurrentUser;
import com.kiments.salescustomers.shared.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/quotations")
@Validated
@Tag(name = "Cotizaciones", description = "Emisión de cotizaciones a clientes, consulta y conversión a venta definitiva")
public class QuotationController {

    private final QuotationService service;
    private final BranchSecurityService securityService;

    public QuotationController(QuotationService service, BranchSecurityService securityService) {
        this.service = service;
        this.securityService = securityService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('QUOTATION_READ') or hasAuthority('QUOTATION_CREATE')")
    @Operation(summary = "Listar cotizaciones con filtros de búsqueda, estado y rango de fechas")
    public ResponseEntity<PageResponse<QuotationDtos.QuotationResponse>> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) QuotationStatus status,
            @RequestParam(required = false) UUID sellerId,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(service.list(query, status, sellerId, branchId, from, to, page, size));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('QUOTATION_CREATE')")
    @Operation(summary = "Crear nueva cotización formal para cliente identificado")
    public ResponseEntity<QuotationDtos.QuotationResponse> create(
            @Valid @RequestBody QuotationDtos.CreateQuotation request,
            HttpServletRequest http) {
        CurrentUser user = securityService.getCurrentUser();
        String bearerToken = http.getHeader(HttpHeaders.AUTHORIZATION);
        QuotationDtos.QuotationResponse created = service.create(request, user, bearerToken);
        return ResponseEntity.created(URI.create("/api/v1/quotations/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('QUOTATION_READ') or hasAuthority('QUOTATION_CREATE')")
    @Operation(summary = "Obtener cotización por ID")
    public ResponseEntity<QuotationDtos.QuotationResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('QUOTATION_CREATE')")
    @Operation(summary = "Actualizar cotización activa (cabecera, cliente, sucursal, ítems, descuento y observaciones)")
    public ResponseEntity<QuotationDtos.QuotationResponse> update(
            @PathVariable UUID id,
            @Valid @RequestBody QuotationDtos.UpdateQuotation request,
            HttpServletRequest http) {
        CurrentUser user = securityService.getCurrentUser();
        String bearerToken = http.getHeader(HttpHeaders.AUTHORIZATION);
        return ResponseEntity.ok(service.update(id, request, user, bearerToken));
    }

    @PostMapping("/{id}/convert-to-sale")
    @PreAuthorize("hasAuthority('SALE_CREATE') and hasAuthority('QUOTATION_CREATE')")
    @Operation(summary = "Convertir cotización en venta comercial de forma atómica e idempotente")
    public ResponseEntity<SaleDtos.SaleResponse> convertToSale(
            @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody QuotationDtos.ConvertQuotationRequest request,
            HttpServletRequest http) {
        CurrentUser user = securityService.getCurrentUser();
        String bearerToken = http.getHeader(HttpHeaders.AUTHORIZATION);
        return ResponseEntity.ok(service.convertToSale(id, request, idempotencyKey, user, bearerToken));
    }
}
