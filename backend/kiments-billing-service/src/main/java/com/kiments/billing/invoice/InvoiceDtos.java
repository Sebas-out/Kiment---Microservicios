package com.kiments.billing.invoice;

import com.kiments.billing.sunat.config.BoletaDispatchMode;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatEnvironment;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class InvoiceDtos {

    private InvoiceDtos() {}

    public record EmitCustomerRequest(
            @NotNull(message = "El tipo de documento del cliente es obligatorio")
            CustomerDocType documentType,

            @Size(max = 30)
            String documentNumber,

            @Size(max = 200)
            String name,

            @Size(max = 350)
            String address,

            @Email(message = "Email de cliente inválido")
            @Size(max = 254)
            String email
    ) {}

    public record EmitItemRequest(
            UUID productId,
            UUID variantId,

            @NotBlank(message = "El SKU del producto es obligatorio")
            @Size(max = 60)
            String sku,

            @NotBlank(message = "La descripción del producto es obligatoria")
            @Size(max = 300)
            String description,

            @Size(max = 10)
            String unitCode,

            @NotNull(message = "La cantidad es obligatoria")
            @DecimalMin(value = "0.001", message = "La cantidad debe ser mayor a cero")
            BigDecimal quantity,

            @NotNull(message = "El precio unitario es obligatorio")
            @DecimalMin(value = "0.00", message = "El precio unitario no puede ser negativo")
            BigDecimal unitPrice,

            @DecimalMin(value = "0.00", message = "El descuento de línea no puede ser negativo")
            BigDecimal discountAmount,

            BigDecimal lineTotal,

            @Size(max = 2)
            String taxAffectionCode
    ) {}

    public record InstallmentRequest(
            @NotNull
            @DecimalMin(value = "0.01", message = "El monto de la cuota debe ser mayor a cero")
            BigDecimal amount,

            @NotNull(message = "La fecha de vencimiento de la cuota es obligatoria")
            LocalDate dueDate
    ) {}

    public record EmitInvoiceRequest(
            @NotNull(message = "El saleId es obligatorio")
            UUID saleId,

            @NotNull(message = "El branchId es obligatorio")
            UUID branchId,

            @NotNull(message = "El tipo de comprobante fiscal es obligatorio (FACTURA o BOLETA)")
            InvoiceType documentType,

            @Size(min = 4, max = 4, message = "La serie fiscal debe tener 4 caracteres")
            String seriesCode,

            @Size(max = 50)
            String originSaleDocumentNumber,

            @Size(min = 3, max = 3)
            String currencyCode,

            @Size(min = 4, max = 4)
            String operationTypeCode,

            Boolean pricesIncludeIgv,

            PaymentCondition paymentCondition,

            BigDecimal creditPendingAmount,

            @Valid
            List<InstallmentRequest> installments,

            @NotNull(message = "Los datos del cliente son obligatorios")
            @Valid
            EmitCustomerRequest customer,

            @NotEmpty(message = "El comprobante debe contener al menos un ítem")
            @Valid
            List<EmitItemRequest> items,

            BigDecimal expectedTotal,

            Boolean asyncDispatch
    ) {}

    public record InvoiceLineResponse(
            UUID id,
            int lineNumber,
            UUID productId,
            UUID variantId,
            String sku,
            String description,
            String unitCode,
            BigDecimal quantity,
            String taxAffectionCode,
            BigDecimal unitPriceInclIgv,
            BigDecimal unitValueExclIgv,
            BigDecimal lineExtensionAmount,
            BigDecimal discountAmount,
            BigDecimal igvAmount,
            BigDecimal lineTotalAmount
    ) {}

    public record InstallmentResponse(
            UUID id,
            int installmentNumber,
            String code,
            BigDecimal amount,
            LocalDate dueDate
    ) {}

    public record InvoiceResponse(
            UUID id,
            UUID saleId,
            String originSaleDocumentNumber,
            UUID branchId,
            String issuerRuc,
            String issuerBusinessName,
            String issuerTradeName,
            String issuerEstablishmentCode,
            SunatEnvironment environment,
            IntegrationMode integrationMode,
            BoletaDispatchMode dispatchMode,
            InvoiceType documentType,
            String sunatDocTypeCode,
            String seriesCode,
            long correlativeNumber,
            String fullDocumentNumber,
            LocalDate issueDate,
            LocalTime issueTime,
            String currencyCode,
            PaymentCondition paymentCondition,
            BigDecimal creditPendingAmount,
            CustomerDocType customerDocType,
            String customerDocTypeCode,
            String customerDocNumber,
            String customerName,
            String customerAddress,
            BigDecimal igvRate,
            BigDecimal taxableAmount,
            BigDecimal discountAmount,
            BigDecimal igvAmount,
            BigDecimal totalAmount,
            String amountInWords,
            InvoiceStatus status,
            boolean simulated,
            boolean hasXml,
            boolean hasCdr,
            String xmlSha256,
            String zipSha256,
            String cdrSha256,
            String xmlDigestValue,
            String qrPayload,
            String sunatResponseCode,
            String sunatDescription,
            List<String> sunatNotes,
            String sunatTicket,
            UUID summaryId,
            UUID voidId,
            Instant acceptedAt,
            Instant createdAt,
            Instant updatedAt,
            long version,
            List<InvoiceLineResponse> lines,
            List<InstallmentResponse> installments
    ) {}

    public record InvoiceStatusResponse(
            UUID invoiceId,
            UUID saleId,
            String fullDocumentNumber,
            SunatEnvironment environment,
            IntegrationMode integrationMode,
            InvoiceStatus status,
            boolean simulated,
            String sunatResponseCode,
            String sunatDescription,
            List<String> sunatNotes,
            String sunatTicket,
            boolean hasXml,
            boolean hasCdr,
            Instant acceptedAt,
            Instant updatedAt
    ) {}

    public record VoidInvoiceRequest(
            @NotBlank(message = "El motivo de la comunicación de baja es obligatorio")
            @Size(max = 200, message = "El motivo no puede exceder 200 caracteres")
            String reason,
            boolean notDelivered
    ) { public VoidInvoiceRequest(String reason){this(reason,false);} }

    public record VoidCommunicationResponse(
            UUID id,
            String voidCode,
            SunatEnvironment environment,
            IntegrationMode integrationMode,
            LocalDate referenceDate,
            LocalDate issueDate,
            String reason,
            SummaryStatus status,
            String sunatTicket,
            String sunatResponseCode,
            String sunatDescription,
            List<UUID> invoiceIds,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record CreateDailySummaryRequest(
            @NotNull(message = "La fecha de emisión de las boletas (referenceDate) es obligatoria")
            LocalDate referenceDate
    ) {}

    public record DailySummaryResponse(
            UUID id,
            String summaryCode,
            SunatEnvironment environment,
            IntegrationMode integrationMode,
            LocalDate referenceDate,
            LocalDate issueDate,
            SummaryStatus status,
            String sunatTicket,
            String sunatResponseCode,
            String sunatDescription,
            List<UUID> invoiceIds,
            Instant createdAt,
            Instant updatedAt
    ) {}
}
