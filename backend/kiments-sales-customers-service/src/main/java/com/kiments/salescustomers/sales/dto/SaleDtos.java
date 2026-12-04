package com.kiments.salescustomers.sales.dto;

import com.kiments.salescustomers.sales.domain.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class SaleDtos {

    private SaleDtos() {}

    public record CreateSaleItem(
            @NotNull(message = "La variante del producto es obligatoria")
            UUID variantId,

            @NotNull(message = "La cantidad es obligatoria")
            @Min(value = 1, message = "La cantidad debe ser un entero positivo mayor a cero")
            Integer quantity,

            @NotNull(message = "El tipo de precio es obligatorio (REGULAR o WHOLESALE)")
            PriceType priceType
    ) {}

    public record CreateSalePayment(
            @NotNull(message = "El método de pago es obligatorio")
            UUID paymentMethodId,

            @NotNull(message = "El monto aplicado al pago es obligatorio")
            @DecimalMin(value = "0.01", message = "El monto aplicado debe ser mayor a 0")
            BigDecimal amountApplied,

            @DecimalMin(value = "0.00", message = "El efectivo recibido no puede ser negativo")
            BigDecimal cashReceived,

            @DecimalMin(value = "0.00", message = "El cambio devuelto no puede ser negativo")
            BigDecimal changeGiven,

            @Size(max = 100, message = "El código de operación no puede exceder 100 caracteres")
            String operationCode,

            LocalDate operationDate,
            LocalTime operationTime
    ) {}

    public record CreateSale(
            UUID branchId,
            UUID customerId,

            @NotNull(message = "El tipo de documento comercial es obligatorio")
            SaleDocumentType documentType,

            String seriesCode,

            @NotEmpty(message = "La venta debe contener al menos un producto")
            @Valid
            List<CreateSaleItem> items,

            DiscountType discountType,

            @DecimalMin(value = "0.00", message = "El valor del descuento no puede ser negativo")
            BigDecimal discountValue,

            @Valid
            List<CreateSalePayment> payments,

            @Size(max = 1000, message = "Las observaciones no pueden exceder 1000 caracteres")
            String observations,

            UUID quotationId
    ) {}

    public record PreviewSaleRequest(
            UUID branchId,
            UUID customerId,
            SaleDocumentType documentType,

            @NotEmpty(message = "Debe enviar al menos un item para previsualizar")
            @Valid
            List<CreateSaleItem> items,

            DiscountType discountType,

            @DecimalMin(value = "0.00")
            BigDecimal discountValue
    ) {}

    public record PreviewResponse(
            BigDecimal subtotal,
            DiscountType discountType,
            BigDecimal discountValue,
            BigDecimal discountAmount,
            BigDecimal total,
            List<PreviewLineResponse> lines
    ) {}

    public record PreviewLineResponse(
            UUID variantId,
            String productName,
            String sku,
            String colorName,
            String sizeName,
            int quantity,
            BigDecimal unitPrice,
            PriceType priceType,
            BigDecimal subtotal,
            BigDecimal discountAmount,
            BigDecimal total
    ) {}

    public record CancelSaleRequest(
            @NotBlank(message = "El motivo de anulación es obligatorio")
            @Size(max = 500, message = "El motivo no puede exceder 500 caracteres")
            String reason
    ) {}

    public record PaymentCorrectionRequest(
            @NotNull(message = "El nuevo método de pago es obligatorio")
            UUID newPaymentMethodId,

            @NotNull(message = "El nuevo monto es obligatorio")
            @DecimalMin(value = "0.01", message = "El nuevo monto debe ser positivo")
            BigDecimal newAmount,

            @Size(max = 100)
            String newOperationCode,

            @NotBlank(message = "El motivo de la corrección es obligatorio")
            @Size(max = 500)
            String reason
    ) {}

    public record SaleResponse(
            UUID id,
            String orderNumber,
            Long orderSequence,
            String seriesCode,
            String documentNumber,
            SaleDocumentType documentType,
            CommercialStatus commercialStatus,
            InternalDocumentStatus internalDocumentStatus,
            FiscalStatus fiscalStatus,
            InventoryStatus inventoryStatus,
            UUID branchId,
            String branchName,
            UUID sellerId,
            String sellerName,
            UUID customerId,
            String customerName,
            String customerDocumentType,
            String customerDocumentNumber,
            String customerAddress,
            String customerPhone,
            String customerEmail,
            BigDecimal subtotal,
            DiscountType discountType,
            BigDecimal discountValue,
            BigDecimal discountAmount,
            BigDecimal total,
            String observations,
            String cancelReason,
            Instant cancelledAt,
            String cancelledBy,
            UUID quotationId,
            List<SaleItemResponse> items,
            List<SalePaymentResponse> payments,
            Instant createdAt,
            Instant updatedAt,
            Long version
    ) {}

    public record SaleItemResponse(
            UUID id,
            int lineNumber,
            UUID productId,
            UUID variantId,
            String productName,
            String sku,
            String colorName,
            String sizeName,
            int quantity,
            PriceType priceType,
            BigDecimal unitPrice,
            BigDecimal subtotal,
            BigDecimal discountAmount,
            BigDecimal total
    ) {}

    public record SalePaymentResponse(
            UUID id,
            UUID paymentMethodId,
            String paymentMethodCode,
            String paymentMethodName,
            String paymentMethodKind,
            String accountReference,
            BigDecimal amountApplied,
            BigDecimal cashReceived,
            BigDecimal changeGiven,
            String operationCode,
            LocalDate operationDate,
            LocalTime operationTime,
            Instant createdAt
    ) {}

    public record OperationLogResponse(
            UUID id,
            SaleOperationType operationType,
            String targetService,
            String idempotencyKey,
            SaleOperationStatus status,
            String errorMessage,
            int retryCount,
            Instant createdAt
    ) {}

    public record OperationStatusResponse(
            UUID saleId,
            String orderNumber,
            Long orderSequence,
            CommercialStatus commercialStatus,
            InventoryStatus inventoryStatus,
            FiscalStatus fiscalStatus,
            List<OperationLogResponse> operations
    ) {}
}
