package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.PageResponse;
import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.sunat.config.SunatEnvironment;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Comprobantes Electrónicos", description = "Emisión, consulta, XML/CDR/PDF, reconciliación, resúmenes diarios y bajas SUNAT")
public class InvoiceController {

    @org.springframework.beans.factory.annotation.Autowired private InvoiceOwnership ownership;
    private final InvoiceEmissionService emissionService;
    private final InvoiceQueryService queryService;
    private final InvoiceReconciliationService reconciliationService;
    private final DailySummaryService summaryService;
    private final VoidCommunicationService voidService;
    private final InvoiceVoidWorkflow voidWorkflow;
    private final BranchSecurityService securityService;

    public InvoiceController(InvoiceEmissionService emissionService,
                             InvoiceQueryService queryService,
                             InvoiceReconciliationService reconciliationService,
                             DailySummaryService summaryService,
                             VoidCommunicationService voidService,
                             BranchSecurityService securityService,InvoiceVoidWorkflow voidWorkflow) {
        this.emissionService = emissionService;
        this.queryService = queryService;
        this.reconciliationService = reconciliationService;
        this.summaryService = summaryService;
        this.voidService = voidService;
        this.securityService = securityService;
        this.voidWorkflow=voidWorkflow;
    }

    @PostMapping("/invoices/emit")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Emitir Factura (01) o Boleta (03) electrónica de forma idempotente desde una venta confirmada")
    public ResponseEntity<InvoiceDtos.InvoiceResponse> emit(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody InvoiceDtos.EmitInvoiceRequest request) {
        ownership.requireSale(request.saleId());
        InvoiceEmissionService.EmitResult result = emissionService.emit(request, idempotencyKey, securityService.getCurrentUser());
        HttpStatus status = result.acceptedAsync() ? HttpStatus.ACCEPTED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.response());
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Listado paginado de comprobantes fiscales con filtros en BD antes de paginar")
    public ResponseEntity<PageResponse<InvoiceDtos.InvoiceResponse>> list(
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) InvoiceType documentType,
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(required = false) SunatEnvironment environment,
            @RequestParam(required = false) UUID saleId,
            @RequestParam(required = false) String seriesCode,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(queryService.listScoped(
                branchId, documentType, status, environment, saleId, seriesCode, query, fromDate, toDate, page, size, ownership.saleIds(branchId)));
    }

    @GetMapping("/invoices/{id}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Obtener detalle completo de comprobante fiscal con control de sucursal")
    public ResponseEntity<InvoiceDtos.InvoiceResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(queryService.getById(id));
    }

    @GetMapping("/invoices/{id}/status")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Consultar estado fiscal actual del comprobante")
    public ResponseEntity<InvoiceDtos.InvoiceStatusResponse> getStatus(@PathVariable UUID id) {
        return ResponseEntity.ok(queryService.getStatus(id));
    }

    @PostMapping("/invoices/{id}/reconcile")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Conciliar estado en SUNAT (getStatusCdr en PRODUCCION o getStatus de ticket) antes de reenviar")
    public ResponseEntity<InvoiceDtos.InvoiceResponse> reconcile(@PathVariable UUID id) {
        return ResponseEntity.ok(reconciliationService.reconcile(id, securityService.getCurrentUser()));
    }

    @PostMapping("/invoices/{id}/retry")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Reintentar envío de un comprobante en estado UNKNOWN o PENDING conservando serie y correlativo")
    public ResponseEntity<InvoiceDtos.InvoiceResponse> retry(@PathVariable UUID id) {
        return ResponseEntity.ok(reconciliationService.retry(id, securityService.getCurrentUser()));
    }

    @GetMapping("/invoices/{id}/xml")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Descargar XML UBL 2.1 firmado del comprobante")
    public ResponseEntity<byte[]> getXml(@PathVariable UUID id) {
        var xml = queryService.getXml(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_XML)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(xml.fileName()).build().toString())
                .body(xml.bytes());
    }

    @GetMapping("/invoices/{id}/cdr")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Descargar ZIP oficial de Constancia de Recepción (CDR) emitida por SUNAT")
    public ResponseEntity<byte[]> getCdr(@PathVariable UUID id) {
        var cdr = queryService.getCdr(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(cdr.fileName()).build().toString())
                .body(cdr.bytes());
    }

    @GetMapping("/invoices/{id}/pdf")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Descargar representación impresa PDF A4 con QR SUNAT")
    public ResponseEntity<byte[]> getPdf(@PathVariable UUID id) {
        var pdf = queryService.getPdfA4(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(pdf.fileName()).build().toString())
                .body(pdf.bytes());
    }

    @GetMapping("/invoices/{id}/ticket")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Descargar representación impresa PDF Ticket térmico 80mm con QR SUNAT")
    public ResponseEntity<byte[]> getTicket(@PathVariable UUID id) {
        var ticket = queryService.getTicket80(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(ticket.fileName()).build().toString())
                .body(ticket.bytes());
    }

    @GetMapping("/invoices/{id}/void-status")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_READ')")
    public ResponseEntity<InvoiceVoidWorkflow.VoidState> voidStatus(@PathVariable UUID id){return ResponseEntity.ok(voidWorkflow.status(id));}

    @GetMapping("/invoices/{id}/void-cdr")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_READ')")
    @Operation(summary="Descargar el CDR de la baja RC/RA, conservando separado el CDR de emisión")
    public ResponseEntity<byte[]> voidCdr(@PathVariable UUID id){
        var cdr=voidWorkflow.cdr(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(cdr.fileName()).build().toString()).body(cdr.bytes());
    }

    @PostMapping("/invoices/{id}/void")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_VOID')")
    @Operation(summary = "Solicitar baja fiscal: factura por RA o boleta por Resumen Diario, sin anular venta ni devolver stock")
    public ResponseEntity<InvoiceDtos.InvoiceResponse> voidInvoice(
            @PathVariable UUID id,
            @Valid @RequestBody InvoiceDtos.VoidInvoiceRequest request) {
        return ResponseEntity.accepted().body(voidWorkflow.request(id, request.reason(), request.notDelivered(), securityService.getCurrentUser()));
    }

    @PostMapping("/summaries/daily")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('FISCAL_SUMMARY_MANAGE')")
    @Operation(summary = "Generar y enviar Resumen Diario (RC) de Boletas pendientes para una fecha de emisión")
    public ResponseEntity<InvoiceDtos.DailySummaryResponse> createDailySummary(
            @Valid @RequestBody InvoiceDtos.CreateDailySummaryRequest request) {
        return ResponseEntity.accepted().body(
                summaryService.sendDailySummary(request.referenceDate(), securityService.getCurrentUser()));
    }

    @GetMapping("/summaries/{id}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('FISCAL_SUMMARY_MANAGE') or hasAuthority('INVOICE_READ')")
    @Operation(summary = "Consultar detalle y estado de un Resumen Diario")
    public ResponseEntity<InvoiceDtos.DailySummaryResponse> getSummary(@PathVariable UUID id) {
        return ResponseEntity.ok(summaryService.getById(id));
    }

    @PostMapping("/summaries/{id}/poll")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('FISCAL_SUMMARY_MANAGE') or hasAuthority('INVOICE_READ')")
    @Operation(summary = "Consultar ticket de Resumen Diario ante SUNAT (getStatus)")
    public ResponseEntity<InvoiceDtos.DailySummaryResponse> pollSummary(@PathVariable UUID id) {
        return ResponseEntity.ok(summaryService.pollTicketStatus(id, securityService.getCurrentUser()));
    }

    @GetMapping("/voids/{id}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_VOID') or hasAuthority('INVOICE_READ')")
    @Operation(summary = "Consultar detalle y estado de una Comunicación de Baja")
    public ResponseEntity<InvoiceDtos.VoidCommunicationResponse> getVoid(@PathVariable UUID id) {
        return ResponseEntity.ok(voidService.getById(id));
    }

    @PostMapping("/voids/{id}/poll")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_VOID') or hasAuthority('INVOICE_READ')")
    @Operation(summary = "Consultar ticket de Comunicación de Baja ante SUNAT (getStatus)")
    public ResponseEntity<InvoiceDtos.VoidCommunicationResponse> pollVoid(@PathVariable UUID id) {
        return ResponseEntity.ok(voidService.pollVoidTicket(id, securityService.getCurrentUser()));
    }

    @PostMapping("/credit-notes")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Endpoint explícito para Notas de Crédito (07): aún no implementado en MVP")
    public ResponseEntity<Void> unsupportedCreditNote() {
        throw new ApiException(HttpStatus.NOT_IMPLEMENTED, "CREDIT_NOTE_NOT_SUPPORTED",
                "La emisión de Notas de Crédito (07) y Notas de Débito (08) aún no está implementada en esta entrega de MS-04.");
    }
}
