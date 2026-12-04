package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.crypto.SecretEncryptionService;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.client.SunatGatewayPort;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatConfig;
import com.kiments.billing.sunat.config.SunatConfigService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Orquestador sin transacción abierta durante llamadas SOAP de Resúmenes Diarios (RC).
 * Toda persistencia pasa por el bean Spring DailySummaryTxService.
 */
@Service
public class DailySummaryService {

    private final DailySummaryTxService txService;
    private final DailySummaryRepository summaryRepository;
    private final SunatConfigService sunatConfigService;
    private final SecretEncryptionService encryptionService;
    private final SunatGatewayPort sunatGateway;

    public DailySummaryService(DailySummaryTxService txService,
                               DailySummaryRepository summaryRepository,
                               SunatConfigService sunatConfigService,
                               SecretEncryptionService encryptionService,
                               SunatGatewayPort sunatGateway) {
        this.txService = txService;
        this.summaryRepository = summaryRepository;
        this.sunatConfigService = sunatConfigService;
        this.encryptionService = encryptionService;
        this.sunatGateway = sunatGateway;
    }

    public InvoiceDtos.DailySummaryResponse sendDailySummary(LocalDate referenceDate, CurrentUser user) {
        DailySummaryTxService.PreparedSummary prepared = txService.prepareDailySummary(referenceDate, user);
        String actorId = user.userId().toString();

        if (prepared.integrationMode() == IntegrationMode.SIMULADO) {
            return txService.applySummaryOutcome(
                    prepared.summaryId(),
                    new SunatDispatchResult.SimulatedAccepted("Resumen diario simulado localmente"),
                    actorId
            );
        }

        SunatDispatchResult res = sunatGateway.sendSummary(new SunatGatewayPort.DispatchRequest(
                prepared.zipFileName(),
                prepared.zipBytes(),
                prepared.billEndpointUrl(),
                prepared.ruc(),
                prepared.solUser(),
                prepared.solPassword()
        ));
        return txService.applySummaryOutcome(prepared.summaryId(), res, actorId);
    }

    public InvoiceDtos.DailySummaryResponse pollTicketStatus(UUID summaryId, CurrentUser user) {
        DailySummary summary = summaryRepository.findDetailedById(summaryId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SUMMARY_NOT_FOUND", "Resumen diario no encontrado"));
        if (summary.getSunatTicket() == null || summary.getStatus() == SummaryStatus.ACCEPTED) {
            return DailySummaryTxService.toResponse(summary);
        }

        SunatConfig cfg = sunatConfigService.requireActiveSunatConfig(summary.getCompany());
        if (cfg.getEnvironment() != summary.getEnvironment()) {
            throw new ApiException(HttpStatus.CONFLICT, "ENVIRONMENT_MISMATCH_FOR_SUMMARY",
                    "El resumen diario pertenece a ambiente " + summary.getEnvironment()
                            + " y la configuración actual apunta a " + cfg.getEnvironment());
        }
        String solPassword = encryptionService.decrypt(cfg.getSolPasswordEncrypted());

        SunatDispatchResult res = sunatGateway.getStatus(
                summary.getSunatTicket(),
                sunatConfigService.resolveBillUrlForEnvironment(summary.getEnvironment()),
                summary.getCompany().getRuc(),
                cfg.getSolUser(),
                solPassword
        );
        return txService.applySummaryOutcome(summaryId, res, user.userId().toString());
    }

    public InvoiceDtos.DailySummaryResponse getById(UUID id) {
        return txService.getById(id);
    }
}
