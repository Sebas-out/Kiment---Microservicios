package com.kiments.salescustomers.sales.service;

import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.numbering.domain.SeriesDocumentType;
import com.kiments.salescustomers.numbering.service.NumberingService;
import com.kiments.salescustomers.ports.billing.BillingClientPort;
import com.kiments.salescustomers.ports.inventory.InventoryClientPort;
import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.sales.repository.SaleOperationRepository;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Componente transaccional dedicado para orquestar las fases de base de datos de la confirmación de venta.
 * Al estar desacoplado como Spring Bean independiente, cada método transaccional es interceptado
 * efectivamente por el proxy AOP de Spring, resolviendo la autoinvocación que provocaba LazyInitializationException.
 */
@Service
public class SaleConfirmationTxService {

    private static final Logger log = LoggerFactory.getLogger(SaleConfirmationTxService.class);

    @org.springframework.beans.factory.annotation.Autowired(required=false) private com.kiments.salescustomers.quotations.repository.QuotationRepository quotations;
    private final SaleRepository saleRepository;
    private final SaleOperationRepository operationRepository;
    private final NumberingService numberingService;
    private final BranchSecurityService securityService;
    private final BillingClientPort billingClient;
    private final AuditService auditService;

    public SaleConfirmationTxService(SaleRepository saleRepository,
                                     SaleOperationRepository operationRepository,
                                     NumberingService numberingService,
                                     BranchSecurityService securityService,
                                     BillingClientPort billingClient,
                                     AuditService auditService) {
        this.saleRepository = saleRepository;
        this.operationRepository = operationRepository;
        this.numberingService = numberingService;
        this.securityService = securityService;
        this.billingClient = billingClient;
        this.auditService = auditService;
    }

    /**
     * Fase 1: Transacción Local de Preparación.
     * Carga la venta con items y customer (vía EntityGraph), inicializa la colección payments dentro de la sesión,
     * valida sucursal, estado comercial, pagos y disponibilidad fiscal.
     * Transiciona el estado a CONFIRMING y extrae los datos necesarios para la llamada a Inventario.
     */
    @Transactional
    public SalePreparationData prepareForConfirmation(UUID saleId, CurrentUser currentUser) {
        Sale sale = saleRepository.findWithItemsById(saleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SALE_NOT_FOUND", "Venta no encontrada"));

        securityService.enforceSaleAccess(sale);

        if (sale.getCommercialStatus() == CommercialStatus.CONFIRMED) {
            throw new ApiException(HttpStatus.CONFLICT, "SALE_ALREADY_CONFIRMED", "La venta ya se encuentra confirmada.");
        }
        if (sale.getCommercialStatus() == CommercialStatus.CANCELLED) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SALE_ALREADY_CANCELLED", "Una venta anulada no puede ser confirmada.");
        }

        // Inicializar pagos y referencias a métodos dentro de la sesión activa
        sale.getPayments().forEach(p -> {
            if (p.getPaymentMethod() != null) {
                p.getPaymentMethod().getId();
            }
        });

        // Validar que los pagos registrados cubran exactamente el total
        BigDecimal totalPaid = sale.getPayments().stream()
                .map(SalePayment::getAmountApplied)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalPaid.compareTo(sale.getTotal()) != 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_AMOUNT_MISMATCH",
                    "Los pagos registrados (S/ " + totalPaid + ") no cubren exactamente el total de la venta (S/ " + sale.getTotal() + ")");
        }

        // Si solicita comprobante fiscal (BOLETA o FACTURA) y Facturación no está disponible, se rechaza
        if (sale.getDocumentType() == SaleDocumentType.BOLETA || sale.getDocumentType() == SaleDocumentType.FACTURA) {
            if (!billingClient.isAvailable()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BILLING_SERVICE_UNAVAILABLE",
                        "La emisión fiscal de comprobantes (" + sale.getDocumentType() + ") requiere el microservicio de Facturación Electrónica (MS-04), " +
                        "el cual aún no está desplegado. Para registrar operaciones comerciales internas utilice NOTA_DE_VENTA.");
            }
        }

        if(sale.getDocumentType()!=SaleDocumentType.NOTA_DE_VENTA && !currentUser.hasPermission("INVOICE_CREATE")) {
            throw new ApiException(HttpStatus.FORBIDDEN,"INVOICE_PERMISSION_REQUIRED","No tienes permiso para emitir comprobantes fiscales");
        }

        // Transición a CONFIRMING si estaba en DRAFT
        if (sale.getCommercialStatus() != CommercialStatus.CONFIRMING) {
            sale.setCommercialStatus(CommercialStatus.CONFIRMING);
            saleRepository.save(sale);
        }

        List<InventoryClientPort.SaleStockItem> stockItems = sale.getItems().stream()
                .map(item -> new InventoryClientPort.SaleStockItem(item.getVariantId(), item.getQuantity()))
                .toList();

        return new SalePreparationData(
                sale.getId(),
                sale.getBranchId(),
                sale.getOrderNumber(),
                sale.getDocumentType(),
                sale.getSeriesCode(),
                sale.getInventoryStatus(),
                sale.getCommercialStatus(),
                stockItems
        );
    }

    /**
     * Fase 3: Transacción Local de Finalización.
     * Asigna serie y correlativo comercial (solo si no fue asignado previamente),
     * actualiza estados a CONFIRMED y DEDUCTED, registra el log de operación exitosa y auditoría,
     * y genera el DTO de respuesta antes de cerrar la sesión activa.
     */
    @Transactional
    public SaleDtos.SaleResponse finalizeConfirmation(UUID saleId,
                                                      InventoryClientPort.SaleStockDeductionResponse deductResponse,
                                                      String idempotencyKey,
                                                      CurrentUser currentUser) {
        Sale sale = saleRepository.findWithItemsById(saleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SALE_NOT_FOUND", "Venta no encontrada"));

        sale.getPayments().forEach(p -> {
            if (p.getPaymentMethod() != null) {
                p.getPaymentMethod().getId();
            }
        });

        // Asignar serie y número comercial atómicamente si es NOTA_DE_VENTA y aún no tiene correlativo
        if (sale.getDocumentType() == SaleDocumentType.NOTA_DE_VENTA && sale.getDocumentNumber() == null) {
            var genNum = numberingService.nextCorrelative(SeriesDocumentType.NOTA_DE_VENTA, sale.getSeriesCode());
            sale.setSeriesCode(genNum.seriesCode());
            sale.setDocumentNumber(genNum.fullDocumentNumber());
            sale.setInternalDocumentStatus(InternalDocumentStatus.EMITTED);
        }

        sale.setCommercialStatus(CommercialStatus.CONFIRMED);
        if(sale.getDocumentType()!=SaleDocumentType.NOTA_DE_VENTA) sale.setFiscalStatus(FiscalStatus.PENDING_BILLING);
        sale.setInventoryStatus(InventoryStatus.DEDUCTED);

        // Registrar operación exitosa de inventario
        SaleOperation op = new SaleOperation(
                UUID.randomUUID(),
                sale,
                SaleOperationType.INVENTORY_DEDUCT,
                "MS-02",
                idempotencyKey,
                SaleOperationStatus.SUCCESS,
                deductResponse != null
                        ? "Deducción confirmada por Inventario. OperationId=" + deductResponse.operationId()
                        : "Deducción previamente confirmada en Inventario."
        );
        if (deductResponse != null) {
            op.setResponsePayload(deductResponse.toString());
        }
        operationRepository.save(op);

        if(sale.getQuotationId()!=null && quotations!=null) quotations.findById(sale.getQuotationId()).ifPresent(quote->{
            quote.setConvertedSaleId(sale.getId());
            quote.setStatus(com.kiments.salescustomers.quotations.domain.QuotationStatus.CONVERTED);
            quotations.save(quote);
        });
        Sale saved = saleRepository.save(sale);
        auditService.log("Sale", saved.getId(), "CONFIRM", currentUser.userId().toString(),
                "Venta confirmada exitosamente. Documento=" + saved.getDocumentNumber());

        return toSaleResponse(saved);
    }

    /**
     * Registra el fallo de una operación externa (Inventario/Facturación).
     * Mantiene la venta en DRAFT para que pueda ser reintentada y registra el log de operación con estado FAILED.
     */
    @Transactional
    public void recordOperationFailure(UUID saleId, SaleOperationType type, String targetService, String key, String error) {
        Sale sale = saleRepository.findById(saleId).orElse(null);
        if (sale != null) {
            SaleOperation op = new SaleOperation(
                    UUID.randomUUID(),
                    sale,
                    type,
                    targetService,
                    key,
                    SaleOperationStatus.FAILED,
                    null
            );
            op.setErrorMessage(error);
            operationRepository.save(op);

            sale.setCommercialStatus(CommercialStatus.DRAFT);
            sale.setInventoryStatus(InventoryStatus.FAILED);
            saleRepository.save(sale);
            log.warn("Operación {} fallida para saleId {}: {}. Venta revertida a DRAFT.", type, saleId, error);
        }
    }

    /**
     * Consulta una venta con sus colecciones inicializadas dentro de una transacción de solo lectura
     * y retorna el DTO completo.
     */
    @Transactional(readOnly = true)
    public SaleDtos.SaleResponse getSaleResponse(UUID saleId) {
        Sale sale = saleRepository.findWithItemsById(saleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SALE_NOT_FOUND", "Venta no encontrada"));
        securityService.enforceSaleAccess(sale);
        sale.getPayments().forEach(p -> {
            if (p.getPaymentMethod() != null) {
                p.getPaymentMethod().getId();
            }
        });
        return toSaleResponse(sale);
    }

    public SaleDtos.SaleResponse toSaleResponse(Sale sale) {
        List<SaleDtos.SaleItemResponse> itemResponses = sale.getItems().stream().map(i -> new SaleDtos.SaleItemResponse(
                i.getId(),
                i.getLineNumber(),
                i.getProductId(),
                i.getVariantId(),
                i.getProductNameSnapshot(),
                i.getSkuSnapshot(),
                i.getColorNameSnapshot(),
                i.getSizeNameSnapshot(),
                i.getQuantity(),
                i.getPriceType(),
                i.getUnitPrice(),
                i.getSubtotal(),
                i.getDiscountAmount(),
                i.getTotal()
        )).toList();

        List<SaleDtos.SalePaymentResponse> paymentResponses = sale.getPayments().stream()
                .map(this::toPaymentResponse)
                .toList();

        return new SaleDtos.SaleResponse(
                sale.getId(),
                sale.getOrderNumber(),
                sale.getOrderSequence(),
                sale.getSeriesCode(),
                sale.getDocumentNumber(),
                sale.getDocumentType(),
                sale.getCommercialStatus(),
                sale.getInternalDocumentStatus(),
                sale.getFiscalStatus(),
                sale.getInventoryStatus(),
                sale.getBranchId(),
                sale.getBranchNameSnapshot(),
                sale.getSellerId(),
                sale.getSellerNameSnapshot(),
                sale.getCustomer() != null ? sale.getCustomer().getId() : null,
                sale.getCustomerNameSnapshot(),
                sale.getCustomerDocTypeSnapshot(),
                sale.getCustomerDocNumSnapshot(),
                sale.getCustomerAddressSnapshot(),
                sale.getCustomerPhoneSnapshot(),
                sale.getCustomerEmailSnapshot(),
                sale.getSubtotal(),
                sale.getDiscountType(),
                sale.getDiscountValue(),
                sale.getDiscountAmount(),
                sale.getTotal(),
                sale.getObservations(),
                sale.getCancelReason(),
                sale.getCancelledAt(),
                sale.getCancelledBy(),
                sale.getQuotationId(),
                itemResponses,
                paymentResponses,
                sale.getCreatedAt(),
                sale.getUpdatedAt(),
                sale.getVersion()
        );
    }

    public SaleDtos.SalePaymentResponse toPaymentResponse(SalePayment p) {
        return new SaleDtos.SalePaymentResponse(
                p.getId(),
                p.getPaymentMethod() != null ? p.getPaymentMethod().getId() : null,
                p.getPaymentMethodCodeSnapshot(),
                p.getPaymentMethodNameSnapshot(),
                p.getPaymentMethodKindSnapshot(),
                p.getAccountReferenceSnapshot(),
                p.getAmountApplied(),
                p.getCashReceived(),
                p.getChangeGiven(),
                p.getOperationCode(),
                p.getOperationDate(),
                p.getOperationTime(),
                p.getCreatedAt()
        );
    }
}
