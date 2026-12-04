package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class InvoiceEmissionService {

    private final InvoicePersistenceTxService txService;
    private final InvoiceRepository invoiceRepository;
    private final List<EmissionStrategy> strategies;

    public InvoiceEmissionService(InvoicePersistenceTxService txService,
                                  InvoiceRepository invoiceRepository,
                                  List<EmissionStrategy> strategies) {
        this.txService = txService;
        this.invoiceRepository = invoiceRepository;
        this.strategies = strategies;
    }

    public record EmitResult(
            boolean acceptedAsync,
            InvoiceDtos.InvoiceResponse response
    ) {}

    public EmitResult emit(InvoiceDtos.EmitInvoiceRequest request, String idempotencyKey, CurrentUser user) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_IDEMPOTENCY_KEY",
                    "La cabecera Idempotency-Key es obligatoria para emitir comprobantes fiscales");
        }

        // Tx1: validar, congelar snapshot, reservar correlativo, firmar, empaquetar y persistir
        var prep = txService.prepareEmission(request, idempotencyKey, user);
        if (prep.replayFromIdempotency()) {
            boolean wasAsync = prep.cachedResponse().status() == InvoiceStatus.PENDING
                    || prep.cachedResponse().status() == InvoiceStatus.PROCESSING;
            return new EmitResult(wasAsync, prep.cachedResponse());
        }

        if (prep.asyncDispatch()) {
            return new EmitResult(true, prep.cachedResponse());
        }

        // Comunicación externa FUERA de transacción de base de datos
        Invoice invoice = invoiceRepository.findDetailedById(prep.invoiceId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Comprobante no encontrado"));

        EmissionStrategy strategy = strategies.stream()
                .filter(s -> s.supports(invoice))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No existe estrategia de emisión para " + invoice.getDocumentType()));

        SunatDispatchResult dispatchResult = strategy.dispatch(new EmissionStrategy.DispatchContext(
                invoice,
                prep.zipFileName(),
                prep.zipBytes(),
                prep.billEndpointUrl(),
                prep.solUser(),
                prep.solPassword()
        ));

        // Tx2: actualizar resultado SUNAT y CDR
        InvoiceDtos.InvoiceResponse updated = txService.applyDispatchOutcome(
                prep.invoiceId(), dispatchResult, user.userId().toString());

        boolean stillPending = updated.status() == InvoiceStatus.PENDING
                || updated.status() == InvoiceStatus.PROCESSING
                || updated.status() == InvoiceStatus.SENT_PENDING_TICKET;
        return new EmitResult(stillPending, updated);
    }
}
