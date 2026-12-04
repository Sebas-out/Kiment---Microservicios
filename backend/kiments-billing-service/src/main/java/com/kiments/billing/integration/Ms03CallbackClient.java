package com.kiments.billing.integration;

import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.invoice.Invoice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Cliente para notificar de forma autenticada e idempotente a MS-03 (Ventas y Clientes)
 * el resultado fiscal definitivo de un comprobante.
 * Si MS-03 aún no expone el endpoint o callbackEnabled=false, el evento permanece en outbox_jobs.
 */
@Component
public class Ms03CallbackClient {

    private static final Logger log = LoggerFactory.getLogger(Ms03CallbackClient.class);

    public record FiscalStatusNotification(
            UUID invoiceId,
            UUID saleId,
            String documentType,
            String fullDocumentNumber,
            String fiscalStatus,
            String sunatResponseCode,
            String sunatDescription,
            String xmlDigestValue,
            Instant updatedAt
    ) {}

    private final BillingProperties properties;
    private final RestClient restClient;

    public Ms03CallbackClient(BillingProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        long cMs = properties.ms03() != null && properties.ms03().connectTimeoutMs() > 0
                ? properties.ms03().connectTimeoutMs() : 3000;
        long rMs = properties.ms03() != null && properties.ms03().readTimeoutMs() > 0
                ? properties.ms03().readTimeoutMs() : 5000;
        rf.setConnectTimeout(Duration.ofMillis(cMs));
        rf.setReadTimeout(Duration.ofMillis(rMs));
        this.restClient = RestClient.builder().requestFactory(rf).build();
    }

    public boolean isEnabled() {
        return properties.ms03() != null && properties.ms03().callbackEnabled() && properties.ms03().serviceToken()!=null && !properties.ms03().serviceToken().isBlank();
    }

    public void notifyFiscalStatus(Invoice invoice, String idempotencyKey) {
        if (!isEnabled()) {
            log.debug("Callback hacia MS-03 deshabilitado; notificación conservada en outbox para invoiceId={}", invoice.getId());
            return;
        }
        String baseUri = properties.ms03().baseUri();
        String serviceToken = properties.ms03().serviceToken();
        FiscalStatusNotification payload = new FiscalStatusNotification(
                invoice.getId(),
                invoice.getSaleId(),
                invoice.getDocumentType().name(),
                invoice.getFullDocumentNumber(),
                invoice.getStatus().name(),
                invoice.getSunatResponseCode(),
                invoice.getSunatDescription(),
                invoice.getXmlDigestValue(),
                Instant.now()
        );

        restClient.post()
                .uri(baseUri + "/api/v1/internal/sales/" + invoice.getSaleId() + "/fiscal-status")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Service-Token", serviceToken != null ? serviceToken : "")
                .header("Idempotency-Key", idempotencyKey)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }
}
