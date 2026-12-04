package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.AuditService;
import com.kiments.billing.crypto.SecretEncryptionService;
import com.kiments.billing.crypto.StorageService;
import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.client.SunatGatewayPort;
import com.kiments.billing.sunat.config.BoletaDispatchMode;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatConfig;
import com.kiments.billing.sunat.config.SunatConfigService;
import com.kiments.billing.sunat.config.SunatEnvironment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class InvoiceReconciliationService {

    private final InvoiceRepository invoiceRepository;
    private final SunatConfigService sunatConfigService;
    private final SecretEncryptionService encryptionService;
    private final StorageService storageService;
    private final SunatGatewayPort sunatGateway;
    private final InvoicePersistenceTxService txService;
    private final DailySummaryService summaryService;
    private final VoidCommunicationService voidService;
    private final BranchSecurityService branchSecurity;
    private final AuditService auditService;
    private final InvoiceMapper mapper;

    public InvoiceReconciliationService(InvoiceRepository invoiceRepository,
                                        SunatConfigService sunatConfigService,
                                        SecretEncryptionService encryptionService,
                                        StorageService storageService,
                                        SunatGatewayPort sunatGateway,
                                        InvoicePersistenceTxService txService,
                                        DailySummaryService summaryService,
                                        VoidCommunicationService voidService,
                                        BranchSecurityService branchSecurity,
                                        AuditService auditService,
                                        InvoiceMapper mapper) {
        this.invoiceRepository = invoiceRepository;
        this.sunatConfigService = sunatConfigService;
        this.encryptionService = encryptionService;
        this.storageService = storageService;
        this.sunatGateway = sunatGateway;
        this.txService = txService;
        this.summaryService = summaryService;
        this.voidService = voidService;
        this.branchSecurity = branchSecurity;
        this.auditService = auditService;
        this.mapper = mapper;
    }

    public InvoiceDtos.InvoiceResponse reconcile(UUID invoiceId, CurrentUser user) {
        Invoice inv = invoiceRepository.findDetailedById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Comprobante no encontrado"));
        branchSecurity.enforceBranchAccess(inv.getBranchId());

        if (inv.getStatus().isTerminalAccepted() || inv.getStatus() == InvoiceStatus.REJECTED
                || inv.getStatus() == InvoiceStatus.VOIDED) {
            return mapper.toResponse(inv);
        }
        if (inv.getIntegrationMode() == IntegrationMode.SIMULADO) {
            return mapper.toResponse(inv);
        }

        if (inv.getVoidId() != null && (inv.getStatus() == InvoiceStatus.VOID_PENDING || inv.getStatus() == InvoiceStatus.UNKNOWN)) {
            voidService.pollVoidTicket(inv.getVoidId(), user);
            return mapper.toResponse(invoiceRepository.findDetailedById(invoiceId).orElseThrow());
        }

        if (inv.getSummaryId() != null) {
            summaryService.pollTicketStatus(inv.getSummaryId(), user);
            return mapper.toResponse(invoiceRepository.findDetailedById(invoiceId).orElseThrow());
        }

        SunatConfig cfg = sunatConfigService.requireActiveSunatConfig(inv.getCompany());
        enforceMatchingEnvironment(inv, cfg);
        String solPassword = encryptionService.decrypt(cfg.getSolPasswordEncrypted());

        if (inv.getSunatTicket() != null && !inv.getSunatTicket().isBlank()) {
            String endpoint = sunatConfigService.resolveBillUrlForEnvironment(inv.getEnvironment());
            SunatDispatchResult ticketRes = sunatGateway.getStatus(
                    inv.getSunatTicket(), endpoint, inv.getIssuerRuc(), cfg.getSolUser(), solPassword);
            if (ticketRes instanceof SunatDispatchResult.TicketInProcess) {
                return mapper.toResponse(inv);
            }
            return txService.applyDispatchOutcome(inv.getId(), ticketRes, user.userId().toString());
        }

        if (inv.getEnvironment() == SunatEnvironment.BETA) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BETA_CONSULT_NOT_AVAILABLE",
                    "SUNAT no publica billConsultService en ambiente BETA. Utilice POST /api/v1/invoices/{id}/retry para reintentar con el mismo XML y correlativo.");
        }

        String consultUrl = sunatConfigService.resolveConsultUrlForEnvironment(inv.getEnvironment());
        SunatDispatchResult cdrRes = sunatGateway.getStatusCdr(new SunatGatewayPort.CdrQueryRequest(
                inv.getIssuerRuc(),
                inv.getSunatDocTypeCode(),
                inv.getSeriesCode(),
                inv.getCorrelativeNumber(),
                consultUrl,
                cfg.getSolUser(),
                solPassword
        ));

        if (cdrRes instanceof SunatDispatchResult.Accepted || cdrRes instanceof SunatDispatchResult.Rejected) {
            return txService.applyDispatchOutcome(inv.getId(), cdrRes, user.userId().toString());
        }

        auditService.log("Invoice", inv.getId(), "RECONCILE_PENDING", user.userId().toString(),
                "CDR aún no encontrado en getStatusCdr; se mantiene estado " + inv.getStatus());
        return mapper.toResponse(inv);
    }

    public InvoiceDtos.InvoiceResponse retry(UUID invoiceId, CurrentUser user) {
        Invoice inv = invoiceRepository.findDetailedById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Comprobante no encontrado"));
        branchSecurity.enforceBranchAccess(inv.getBranchId());

        if (inv.getStatus().isTerminalAccepted() || inv.getStatus() == InvoiceStatus.REJECTED
                || inv.getStatus() == InvoiceStatus.VOIDED) {
            throw new ApiException(HttpStatus.CONFLICT, "INVOICE_NOT_RETRYABLE",
                    "El comprobante se encuentra en estado final " + inv.getStatus() + " y no debe reenviarse");
        }
        if (inv.getStatus() == InvoiceStatus.VOID_PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "INVOICE_VOID_PENDING",
                    "El comprobante tiene una comunicación de baja en curso; consulte el estado con POST /api/v1/invoices/{id}/reconcile o /voids/{id}/poll");
        }
        if (inv.getDispatchMode() == BoletaDispatchMode.RESUMEN_DIARIO || inv.getSummaryId() != null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SUMMARY_MANAGED_INVOICE",
                    "La boleta pertenece al flujo RESUMEN_DIARIO; envíe el resumen con POST /api/v1/summaries/daily o consulte /summaries/{id}/poll");
        }

        if (inv.getIntegrationMode() == IntegrationMode.SIMULADO) {
            return txService.applyDispatchOutcome(inv.getId(),
                    new SunatDispatchResult.SimulatedAccepted("Reintento simulado localmente."), user.userId().toString());
        }

        SunatConfig cfg = sunatConfigService.requireActiveSunatConfig(inv.getCompany());
        enforceMatchingEnvironment(inv, cfg);
        String solPassword = encryptionService.decrypt(cfg.getSolPasswordEncrypted());

        // En PRODUCCION, si el estado es UNKNOWN, conciliar antes de reenviar sendBill para evitar error 1033
        if (inv.getEnvironment() == SunatEnvironment.PRODUCCION && inv.getStatus() == InvoiceStatus.UNKNOWN) {
            String consultUrl = sunatConfigService.resolveConsultUrlForEnvironment(inv.getEnvironment());
            SunatDispatchResult cdrCheck = sunatGateway.getStatusCdr(new SunatGatewayPort.CdrQueryRequest(
                    inv.getIssuerRuc(),
                    inv.getSunatDocTypeCode(),
                    inv.getSeriesCode(),
                    inv.getCorrelativeNumber(),
                    consultUrl,
                    cfg.getSolUser(),
                    solPassword
            ));
            if (cdrCheck instanceof SunatDispatchResult.Accepted || cdrCheck instanceof SunatDispatchResult.Rejected) {
                return txService.applyDispatchOutcome(inv.getId(), cdrCheck, user.userId().toString());
            }
        }

        if (inv.getStatus() == InvoiceStatus.UNKNOWN) {
            throw new ApiException(HttpStatus.CONFLICT, "RECONCILIATION_REQUIRED", "Resultado incierto: consultar antes de reenviar; no se autoriza un reenvío ciego.");
        }
        byte[] zipBytes = storageService.read(inv.getZipStorageKey());
        String zipFileName = inv.getIssuerRuc() + "-" + inv.getSunatDocTypeCode() + "-" + inv.getFullDocumentNumber() + ".zip";
        String billUrl = sunatConfigService.resolveBillUrlForEnvironment(inv.getEnvironment());

        SunatDispatchResult res = sunatGateway.sendBill(new SunatGatewayPort.DispatchRequest(
                zipFileName,
                zipBytes,
                billUrl,
                inv.getIssuerRuc(),
                cfg.getSolUser(),
                solPassword
        ));
        return txService.applyDispatchOutcome(inv.getId(), res, user.userId().toString());
    }

    private void enforceMatchingEnvironment(Invoice inv, SunatConfig cfg) {
        if (cfg.getEnvironment() != inv.getEnvironment()) {
            throw new ApiException(HttpStatus.CONFLICT, "ENVIRONMENT_MISMATCH_FOR_DOCUMENT",
                    "El comprobante " + inv.getFullDocumentNumber() + " fue generado para ambiente "
                            + inv.getEnvironment() + " y la configuración actual apunta a " + cfg.getEnvironment()
                            + "; se bloquea envío cruzado para evitar fuga entre BETA y PRODUCCION.");
        }
    }
}
