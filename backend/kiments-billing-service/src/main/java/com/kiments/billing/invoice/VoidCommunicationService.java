package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.crypto.SecretEncryptionService;
import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.client.SunatGatewayPort;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatConfig;
import com.kiments.billing.sunat.config.SunatConfigService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Orquestador sin transacción abierta durante llamadas SOAP de Comunicación de Baja (RA).
 * Toda persistencia pasa por el bean Spring VoidCommunicationTxService.
 */
@Service
public class VoidCommunicationService {

    private final VoidCommunicationTxService txService;
    private final VoidCommunicationRepository voidRepository;
    private final SunatConfigService sunatConfigService;
    private final SecretEncryptionService encryptionService;
    private final SunatGatewayPort sunatGateway;
    private final BranchSecurityService branchSecurity;

    public VoidCommunicationService(VoidCommunicationTxService txService,
                                    VoidCommunicationRepository voidRepository,
                                    SunatConfigService sunatConfigService,
                                    SecretEncryptionService encryptionService,
                                    SunatGatewayPort sunatGateway,
                                    BranchSecurityService branchSecurity) {
        this.txService = txService;
        this.voidRepository = voidRepository;
        this.sunatConfigService = sunatConfigService;
        this.encryptionService = encryptionService;
        this.sunatGateway = sunatGateway;
        this.branchSecurity = branchSecurity;
    }

    public InvoiceDtos.VoidCommunicationResponse voidFactura(UUID invoiceId, String reason, CurrentUser user) {
        VoidCommunicationTxService.PreparedVoid prepared = txService.prepareVoid(invoiceId, reason, user);
        String actorId = user.userId().toString();

        if (prepared.integrationMode() == IntegrationMode.SIMULADO) {
            return txService.applyVoidOutcome(
                    prepared.voidId(),
                    new SunatDispatchResult.SimulatedAccepted("Baja simulada localmente"),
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
        return txService.applyVoidOutcome(prepared.voidId(), res, actorId);
    }

    public InvoiceDtos.VoidCommunicationResponse pollVoidTicket(UUID voidId, CurrentUser user) {
        VoidCommunication vc = voidRepository.findDetailedById(voidId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "VOID_NOT_FOUND", "Comunicación de baja no encontrada"));
        if (!vc.getItems().isEmpty()) {
            branchSecurity.enforceBranchAccess(vc.getItems().get(0).getInvoice().getBranchId());
        }
        if (vc.getSunatTicket() == null || vc.getStatus() == SummaryStatus.ACCEPTED) {
            return VoidCommunicationTxService.toResponse(vc);
        }

        SunatConfig cfg = sunatConfigService.requireActiveSunatConfig(vc.getCompany());
        if (cfg.getEnvironment() != vc.getEnvironment()) {
            throw new ApiException(HttpStatus.CONFLICT, "ENVIRONMENT_MISMATCH_FOR_VOID",
                    "La comunicación de baja pertenece a ambiente " + vc.getEnvironment()
                            + " y la configuración actual apunta a " + cfg.getEnvironment());
        }
        String solPassword = encryptionService.decrypt(cfg.getSolPasswordEncrypted());
        SunatDispatchResult res = sunatGateway.getStatus(
                vc.getSunatTicket(),
                sunatConfigService.resolveBillUrlForEnvironment(vc.getEnvironment()),
                vc.getCompany().getRuc(),
                cfg.getSolUser(),
                solPassword
        );
        return txService.applyVoidOutcome(voidId, res, user.userId().toString());
    }

    public InvoiceDtos.VoidCommunicationResponse getById(UUID id) {
        return txService.getById(id);
    }
}
