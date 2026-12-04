package com.kiments.salescustomers.quotations.dto;

import com.kiments.salescustomers.quotations.domain.QuotationStatus;
import com.kiments.salescustomers.sales.domain.PriceType;
import com.kiments.salescustomers.sales.domain.SaleDocumentType;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class QuotationDtos {

    private QuotationDtos() {}

    public record CreateItem(
            @NotNull(message = "La variante es obligatoria")
            UUID variantId,

            @NotNull(message = "La cantidad es obligatoria")
            @Min(value = 1, message = "La cantidad debe ser mayor a 0")
            Integer quantity,

            @NotNull(message = "El tipo de precio es obligatorio (REGULAR o WHOLESALE)")
            PriceType priceType,

            String imageUrl
    ) {}

    public record CreateQuotation(
            @NotNull(message = "El cliente es obligatorio para emitir una cotización")
            UUID customerId,

            UUID branchId,
            String seriesCode,

            @NotEmpty(message = "La cotización debe incluir al menos un producto")
            @Valid
            List<CreateItem> items,

            @DecimalMin(value = "0.00", message = "El descuento no puede ser negativo")
            BigDecimal discountAmount,

            @Size(max = 1500, message = "Las observaciones no pueden exceder 1500 caracteres")
            String observations
    ) {}

    public record UpdateQuotation(
            UUID customerId,
            UUID branchId,

            @Valid
            List<CreateItem> items,

            @DecimalMin(value = "0.00", message = "El descuento no puede ser negativo")
            BigDecimal discountAmount,

            @Size(max = 1500, message = "Las observaciones no pueden exceder 1500 caracteres")
            String observations,

            @Min(value = 0, message = "La versión de la cotización debe ser mayor o igual a 0")
            Long version
    ) {
        public UpdateQuotation(String observations) {
            this(null, null, null, null, observations, null);
        }
    }

    public record ConvertQuotationRequest(
            @NotNull(message = "El tipo de comprobante para la venta es obligatorio")
            SaleDocumentType documentType,

            String seriesCode,

            @NotEmpty(message = "Debe proporcionar los pagos que cubren la venta")
            @Valid
            List<SaleDtos.CreateSalePayment> payments,

            @Size(max = 1000)
            String observations
    ) {}

    public record QuotationResponse(
            UUID id,
            String quotationNumber,
            String seriesCode,
            UUID customerId,
            String customerName,
            String customerDocumentType,
            String customerDocumentNumber,
            String customerPhone,
            String customerEmail,
            String customerAddress,
            UUID branchId,
            String branchName,
            UUID sellerId,
            String sellerName,
            BigDecimal subtotal,
            BigDecimal discountAmount,
            BigDecimal total,
            QuotationStatus status,
            String observations,
            UUID convertedSaleId,
            List<QuotationItemResponse> items,
            Instant createdAt,
            Instant updatedAt,
            Long version
    ) {}

    public record QuotationItemResponse(
            UUID id,
            int lineNumber,
            UUID productId,
            UUID variantId,
            String productName,
            String sku,
            String colorName,
            String sizeName,
            String imageUrl,
            int quantity,
            PriceType priceType,
            BigDecimal unitPrice,
            BigDecimal subtotal
    ) {}
}
