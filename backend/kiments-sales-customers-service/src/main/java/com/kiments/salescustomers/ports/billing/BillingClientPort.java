package com.kiments.salescustomers.ports.billing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public interface BillingClientPort {

    record BillingEmissionRequest(
            UUID saleId,
            String documentType,
            String seriesCode,
            String documentNumber,
            String customerDocumentType,
            String customerDocumentNumber,
            String customerName,
            String customerAddress,
            BigDecimal subtotal,
            BigDecimal igv,
            BigDecimal total
    ) {}

    record BillingEmissionResponse(
            UUID invoiceId,
            String documentType,
            String fullDocumentNumber,
            String status,
            String sunatResponseCode,
            String sunatDescription,
            String hashCdr,
            Instant issuedAt
    ) {}

    boolean isAvailable();

    BillingEmissionResponse emitDocument(BillingEmissionRequest request, String idempotencyKey, String bearerToken);
}
