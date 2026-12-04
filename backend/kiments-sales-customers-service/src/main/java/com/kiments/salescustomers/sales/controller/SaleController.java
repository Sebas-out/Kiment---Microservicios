package com.kiments.salescustomers.sales.controller;

import com.kiments.salescustomers.sales.domain.CommercialStatus;
import com.kiments.salescustomers.sales.domain.SaleDocumentType;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.sales.service.SaleService;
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
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sales")
@Validated
@Tag(name = "Ventas POS", description = "Previsualización, registro de borrador, confirmación con inventario y anulación de ventas")
public class SaleController {

    private final SaleService service;
    private final BranchSecurityService securityService;

    public SaleController(SaleService service, BranchSecurityService securityService) {
        this.service = service;
        this.securityService = securityService;
    }

    @PostMapping("/preview")
    @PreAuthorize("hasAuthority('SALE_CREATE')")
    @Operation(summary = "Previsualizar importes, descuentos por línea y total de venta sin persistir ni reservar stock")
    public ResponseEntity<SaleDtos.PreviewResponse> preview(
            @Valid @RequestBody SaleDtos.PreviewSaleRequest request,
            HttpServletRequest http) {
        CurrentUser user = securityService.getCurrentUser();
        String bearerToken = http.getHeader(HttpHeaders.AUTHORIZATION);
        return ResponseEntity.ok(service.preview(request, user, bearerToken));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('SALE_CREATE')")
    @Operation(summary = "Crear borrador persistente de venta (DRAFT) con snapshots inmutables")
    public ResponseEntity<SaleDtos.SaleResponse> createDraft(
            @Valid @RequestBody SaleDtos.CreateSale request,
            HttpServletRequest http) {
        CurrentUser user = securityService.getCurrentUser();
        String bearerToken = http.getHeader(HttpHeaders.AUTHORIZATION);
        SaleDtos.SaleResponse created = service.createDraft(request, user, bearerToken);
        return ResponseEntity.created(URI.create("/api/v1/sales/" + created.id())).body(created);
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('SALE_CREATE')")
    @Operation(summary = "Confirmar venta de forma idempotente: descuenta stock en Inventario y asigna serie comercial")
    public ResponseEntity<SaleDtos.SaleResponse> confirm(
            @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            HttpServletRequest http) {
        CurrentUser user = securityService.getCurrentUser();
        String bearerToken = http.getHeader(HttpHeaders.AUTHORIZATION);
        return ResponseEntity.ok(service.confirm(id, idempotencyKey, user, bearerToken));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SALE_READ') or hasAuthority('SALE_CREATE')")
    @Operation(summary = "Historial paginado de ventas con filtros dinámicos y control de alcance por sucursal")
    public ResponseEntity<PageResponse<SaleDtos.SaleResponse>> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String orderNumber,
            @RequestParam(required = false) Long orderSequence,
            @RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) UUID sellerId,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) SaleDocumentType documentType,
            @RequestParam(required = false) CommercialStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(service.list(query, orderNumber, orderSequence, customerId, sellerId, branchId, documentType, status, from, to, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('SALE_READ') or hasAuthority('SALE_CREATE')")
    @Operation(summary = "Obtener detalle completo de venta con items, pagos y snapshots")
    public ResponseEntity<SaleDtos.SaleResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @GetMapping("/{id}/operation-status")
    @PreAuthorize("hasAuthority('SALE_READ') or hasAuthority('SALE_CREATE')")
    @Operation(summary = "Consultar estado de operaciones distribuidas con Inventario y Facturación")
    public ResponseEntity<SaleDtos.OperationStatusResponse> getOperationStatus(@PathVariable UUID id) {
        return ResponseEntity.ok(service.getOperationStatus(id));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('SALE_CANCEL') or hasRole('ADMIN')")
    @Operation(summary = "Anular venta: devuelve mercadería a Inventario y anula comprobante interno")
    public ResponseEntity<SaleDtos.SaleResponse> cancel(
            @PathVariable UUID id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SaleDtos.CancelSaleRequest request,
            HttpServletRequest http) {
        CurrentUser user = securityService.getCurrentUser();
        String bearerToken = http.getHeader(HttpHeaders.AUTHORIZATION);
        return ResponseEntity.ok(service.cancel(id, request, idempotencyKey, user, bearerToken));
    }

    @GetMapping("/{id}/payments")
    @PreAuthorize("hasAuthority('SALE_READ') or hasAuthority('PAYMENT_READ')")
    @Operation(summary = "Consultar pagos registrados de una venta")
    public ResponseEntity<List<SaleDtos.SalePaymentResponse>> getPayments(@PathVariable UUID id) {
        return ResponseEntity.ok(service.getPayments(id));
    }

    @PostMapping("/{id}/payments/{paymentId}/corrections")
    @PreAuthorize("hasAuthority('PAYMENT_CORRECT') or hasRole('ADMIN')")
    @Operation(summary = "Corrección administrativa de pago con auditoría obligatoria")
    public ResponseEntity<SaleDtos.SalePaymentResponse> correctPayment(
            @PathVariable UUID id,
            @PathVariable UUID paymentId,
            @Valid @RequestBody SaleDtos.PaymentCorrectionRequest request) {
        CurrentUser user = securityService.getCurrentUser();
        return ResponseEntity.ok(service.correctPayment(id, paymentId, request, user));
    }
}
