package com.kiments.billing.invoice;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiments.billing.sunat.config.IntegrationMode;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Component
public class InvoiceMapper {

    private final ObjectMapper objectMapper;

    public InvoiceMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public InvoiceDtos.InvoiceResponse toResponse(Invoice inv) {
        List<InvoiceDtos.InvoiceLineResponse> lineDtos = inv.getLines().stream()
                .map(l -> new InvoiceDtos.InvoiceLineResponse(
                        l.getId(),
                        l.getLineNumber(),
                        l.getProductId(),
                        l.getVariantId(),
                        l.getSku(),
                        l.getDescription(),
                        l.getUnitCode(),
                        l.getQuantity(),
                        l.getTaxAffectionCode(),
                        l.getUnitPriceInclIgv(),
                        l.getUnitValueExclIgv(),
                        l.getLineExtensionAmount(),
                        l.getDiscountAmount(),
                        l.getIgvAmount(),
                        l.getLineTotalAmount()
                )).toList();

        List<InvoiceDtos.InstallmentResponse> instDtos = inv.getInstallments().stream()
                .map(i -> new InvoiceDtos.InstallmentResponse(
                        i.getId(),
                        i.getInstallmentNumber(),
                        i.getCode(),
                        i.getAmount(),
                        i.getDueDate()
                )).toList();

        return new InvoiceDtos.InvoiceResponse(
                inv.getId(),
                inv.getSaleId(),
                inv.getOriginSaleDocNumber(),
                inv.getBranchId(),
                inv.getIssuerRuc(),
                inv.getIssuerBusinessName(),
                inv.getIssuerTradeName(),
                inv.getIssuerEstablishmentCode(),
                inv.getEnvironment(),
                inv.getIntegrationMode(),
                inv.getDispatchMode(),
                inv.getDocumentType(),
                inv.getSunatDocTypeCode(),
                inv.getSeriesCode(),
                inv.getCorrelativeNumber(),
                inv.getFullDocumentNumber(),
                inv.getIssueDate(),
                inv.getIssueTime(),
                inv.getCurrencyCode(),
                inv.getPaymentCondition(),
                inv.getCreditPendingAmount(),
                inv.getCustomerDocType(),
                inv.getCustomerDocTypeCode(),
                inv.getCustomerDocNumber(),
                inv.getCustomerName(),
                inv.getCustomerAddress(),
                inv.getIgvRate(),
                inv.getTaxableAmount(),
                inv.getDiscountAmount(),
                inv.getIgvAmount(),
                inv.getTotalAmount(),
                inv.getAmountInWords(),
                inv.getStatus(),
                inv.getIntegrationMode() == IntegrationMode.SIMULADO,
                inv.getXmlStorageKey() != null,
                inv.getCdrStorageKey() != null,
                inv.getXmlSha256(),
                inv.getZipSha256(),
                inv.getCdrSha256(),
                inv.getXmlDigestValue(),
                inv.getQrPayload(),
                inv.getSunatResponseCode(),
                inv.getSunatDescription(),
                parseNotes(inv.getSunatNotes()),
                inv.getSunatTicket(),
                inv.getSummaryId(),
                inv.getVoidId(),
                inv.getAcceptedAt(),
                inv.getCreatedAt(),
                inv.getUpdatedAt(),
                inv.getVersion(),
                lineDtos,
                instDtos
        );
    }

    public InvoiceDtos.InvoiceStatusResponse toStatusResponse(Invoice inv) {
        return new InvoiceDtos.InvoiceStatusResponse(
                inv.getId(),
                inv.getSaleId(),
                inv.getFullDocumentNumber(),
                inv.getEnvironment(),
                inv.getIntegrationMode(),
                inv.getStatus(),
                inv.getIntegrationMode() == IntegrationMode.SIMULADO,
                inv.getSunatResponseCode(),
                inv.getSunatDescription(),
                parseNotes(inv.getSunatNotes()),
                inv.getSunatTicket(),
                inv.getXmlStorageKey() != null,
                inv.getCdrStorageKey() != null,
                inv.getAcceptedAt(),
                inv.getUpdatedAt()
        );
    }

    public String serializeNotes(List<String> notes) {
        if (notes == null || notes.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(notes);
        } catch (Exception ex) {
            return null;
        }
    }

    public List<String> parseNotes(String raw) {
        if (raw == null || raw.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(raw, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of(raw);
        }
    }
}
