package com.kiments.billing.worker;



import com.kiments.billing.config.BillingProperties;

import com.kiments.billing.crypto.SecretEncryptionService;

import com.kiments.billing.crypto.StorageService;

import com.kiments.billing.integration.Ms03CallbackClient;

import com.kiments.billing.invoice.*;

import com.kiments.billing.sunat.client.SunatDispatchResult;

import com.kiments.billing.sunat.client.SunatGatewayPort;

import com.kiments.billing.sunat.config.*;

import org.slf4j.Logger;

import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.scheduling.annotation.Scheduled;

import org.springframework.stereotype.Component;



import java.util.List;

import java.util.UUID;



/**

 * Worker persistente en PostgreSQL (sin Kafka/Redis) para:

 * - Reanudar trabajos tras reinicio.

 * - Recuperar locks vencidos entre múltiples instancias usando OutboxTxService (sin self-invocation).

 * - Aplicar backoff exponencial con jitter sin almacenar JWT de usuario.

 */

@Component

public class OutboxWorker {



    private static final Logger log = LoggerFactory.getLogger(OutboxWorker.class);




    private final String workerId;

    private final OutboxTxService outboxTxService;

    private final OutboxJobRepository outboxRepository;

    private final InvoiceRepository invoiceRepository;

    private final DailySummaryRepository summaryRepository;

    private final VoidCommunicationRepository voidRepository;

    private final SunatConfigService sunatConfigService;

    private final SecretEncryptionService encryptionService;

    private final StorageService storageService;

    private final SunatGatewayPort sunatGateway;

    private final InvoicePersistenceTxService txService;

    private final DailySummaryTxService summaryTxService;

    private final VoidCommunicationTxService voidTxService;

    private final Ms03CallbackClient ms03CallbackClient;

    private final BillingProperties properties;



    @Autowired

    public OutboxWorker(OutboxTxService outboxTxService,

                        OutboxJobRepository outboxRepository,

                        InvoiceRepository invoiceRepository,

                        DailySummaryRepository summaryRepository,

                        VoidCommunicationRepository voidRepository,

                        SunatConfigService sunatConfigService,

                        SecretEncryptionService encryptionService,

                        StorageService storageService,

                        SunatGatewayPort sunatGateway,

                        InvoicePersistenceTxService txService,

                        DailySummaryTxService summaryTxService,

                        VoidCommunicationTxService voidTxService,

                        Ms03CallbackClient ms03CallbackClient,

                        BillingProperties properties) {

        this(

                outboxTxService, outboxRepository, invoiceRepository, summaryRepository, voidRepository,

                sunatConfigService, encryptionService, storageService, sunatGateway,

                txService, summaryTxService, voidTxService, ms03CallbackClient, properties,

                "billing-worker-" + UUID.randomUUID().toString().substring(0, 8)

        );

    }



    public OutboxWorker(OutboxTxService outboxTxService,

                        OutboxJobRepository outboxRepository,

                        InvoiceRepository invoiceRepository,

                        DailySummaryRepository summaryRepository,

                        VoidCommunicationRepository voidRepository,

                        SunatConfigService sunatConfigService,

                        SecretEncryptionService encryptionService,

                        StorageService storageService,

                        SunatGatewayPort sunatGateway,

                        InvoicePersistenceTxService txService,

                        DailySummaryTxService summaryTxService,

                        VoidCommunicationTxService voidTxService,

                        Ms03CallbackClient ms03CallbackClient,

                        BillingProperties properties,

                        String workerId) {

        this.outboxTxService = outboxTxService;

        this.outboxRepository = outboxRepository;

        this.invoiceRepository = invoiceRepository;

        this.summaryRepository = summaryRepository;

        this.voidRepository = voidRepository;

        this.sunatConfigService = sunatConfigService;

        this.encryptionService = encryptionService;

        this.storageService = storageService;

        this.sunatGateway = sunatGateway;

        this.txService = txService;

        this.summaryTxService = summaryTxService;

        this.voidTxService = voidTxService;

        this.ms03CallbackClient = ms03CallbackClient;

        this.properties = properties;

        this.workerId = workerId;

    }



    public String getWorkerId() {

        return workerId;

    }



    @Scheduled(fixedDelayString = "${app.worker.poll-delay-ms:5000}")

    public void pollAndProcess() {

        if (properties.worker() == null || !properties.worker().enabled()) {

            return;

        }

        processAvailableBatch(10);

    }



    /**

     * Ejecuta un ciclo de claiming + procesamiento sin @Scheduled ni bloqueo largo de BD.

     */

    public int processAvailableBatch(int batchSize) {

        List<UUID> jobIds = claimBatch(batchSize);

        for (UUID jobId : jobIds) {

            processSingleJob(jobId);

        }

        return jobIds.size();

    }



    public List<UUID> claimBatch(int batchSize) {

        long lockSec = properties.worker() != null && properties.worker().lockDurationSeconds() > 0

                ? properties.worker().lockDurationSeconds() : 120L;

        return outboxTxService.claimBatch(workerId, batchSize, lockSec);

    }



    public void processSingleJob(UUID jobId) {

        OutboxJob job = outboxRepository.findById(jobId).orElse(null);

        if (job == null || job.getStatus() != OutboxJob.Status.LOCKED) {

            return;

        }

        try {

            boolean done = executeJobLogic(job);

            if (done) {

                outboxTxService.markCompleted(jobId);

            } else {

                outboxTxService.reschedule(jobId, "Operación aún en proceso o transitoria; se reintentará con backoff");

            }

        } catch (NonRetryableOutboxException ex) {

            log.warn("Job {} [{}] detenido sin reintentos: {}", jobId, job.getJobType(), ex.getMessage());

            if(ex.getMessage()!=null && ex.getMessage().contains("Configuración")) outboxTxService.pauseForConfiguration(jobId);
            else outboxTxService.markFailedPermanent(jobId, ex.getMessage());

        } catch (Exception ex) {

            log.warn("Fallo ejecutando job {} [{}]: {}", jobId, job.getJobType(), ex.getMessage());

            if(ex.getMessage()!=null && ex.getMessage().startsWith("SUNAT_CONFIGURATION")) outboxTxService.pauseForConfiguration(jobId);
            else outboxTxService.reschedule(jobId, ex.getMessage());

        }

    }



    @Autowired private com.kiments.billing.invoice.FiscalVoidDispatchService fiscalVoids;

    private boolean executeJobLogic(OutboxJob job) {

        return switch (job.getJobType()) {

            case "EMIT_BILL", "RECONCILE_OR_RETRY_BILL" -> handleInvoiceBillJob(job.getAggregateId());

            case "POLL_SUMMARY_TICKET" -> handleSummaryPollJob(job.getAggregateId());

            case "POLL_VOID_TICKET" -> handleVoidPollJob(job.getAggregateId());
            case "SEND_FISCAL_VOID", "SEND_FISCAL_SUMMARY" -> {
                try { yield fiscalVoids.dispatch(job.getAggregateId(),job.getJobType().equals("SEND_FISCAL_SUMMARY")); }
                catch(com.kiments.billing.invoice.FiscalVoidDispatchService.AttentionRequired error){throw new NonRetryableOutboxException(error.getMessage());}
            }

            case "NOTIFY_MS03_STATUS" -> handleNotifyMs03(job.getAggregateId(), job.getId());

            default -> true;

        };

    }



    private boolean handleInvoiceBillJob(UUID invoiceId) {

        Invoice inv = invoiceRepository.findDetailedById(invoiceId).orElse(null);

        if (inv == null || inv.getStatus().isTerminalAccepted()

                || inv.getStatus() == InvoiceStatus.REJECTED || inv.getStatus() == InvoiceStatus.VOIDED || inv.getStatus()==InvoiceStatus.VOID_PENDING) {

            return true;

        }

        if (inv.getDispatchMode() == BoletaDispatchMode.RESUMEN_DIARIO || inv.getSummaryId() != null) {

            log.warn("Job omitido para invoice {} porque pertenece al flujo RESUMEN_DIARIO", invoiceId);

            return true;

        }

        if (inv.getIntegrationMode() == IntegrationMode.SIMULADO) {

            txService.applyDispatchOutcome(inv.getId(),

                    new SunatDispatchResult.SimulatedAccepted("Procesado en modo SIMULADO por worker"), workerId);

            return true;

        }



        SunatConfig cfg = sunatConfigService.requireActiveSunatConfig(inv.getCompany());

        if (cfg.getEnvironment() != inv.getEnvironment()) {

            throw new NonRetryableOutboxException(

                    "Cambio de ambiente detectado (comprobante=" + inv.getEnvironment()

                            + ", configActual=" + cfg.getEnvironment() + "); se bloquea envío cruzado.");

        }

        if (cfg.getSolUser() == null || cfg.getSolPasswordEncrypted() == null) {

            throw new NonRetryableOutboxException("Faltan credenciales SOL para procesar envío de " + inv.getFullDocumentNumber());

        }

        String solPass = encryptionService.decrypt(cfg.getSolPasswordEncrypted());



        if (inv.getEnvironment() == SunatEnvironment.PRODUCCION && inv.getStatus() == InvoiceStatus.UNKNOWN) {

            SunatDispatchResult cdr = sunatGateway.getStatusCdr(new SunatGatewayPort.CdrQueryRequest(

                    inv.getIssuerRuc(), inv.getSunatDocTypeCode(), inv.getSeriesCode(),

                    inv.getCorrelativeNumber(),

                    sunatConfigService.resolveConsultUrlForEnvironment(inv.getEnvironment()),

                    cfg.getSolUser(), solPass

            ));

            if (cdr instanceof SunatDispatchResult.Accepted || cdr instanceof SunatDispatchResult.Rejected) {

                txService.applyDispatchOutcome(inv.getId(), cdr, workerId);

                return true;

            }

        }



        // UNKNOWN can only be reconciled; absence of a CDR never authorizes resending.

        if (inv.getStatus() == InvoiceStatus.UNKNOWN) {

            return false;

        }

        byte[] zipBytes = storageService.read(inv.getZipStorageKey());

        String zipFileName = inv.getIssuerRuc() + "-" + inv.getSunatDocTypeCode() + "-" + inv.getFullDocumentNumber() + ".zip";



        SunatDispatchResult res = sunatGateway.sendBill(new SunatGatewayPort.DispatchRequest(

                zipFileName, zipBytes,

                sunatConfigService.resolveBillUrlForEnvironment(inv.getEnvironment()),

                inv.getIssuerRuc(), cfg.getSolUser(), solPass

        ));




        if (res instanceof SunatDispatchResult.ConfigurationFailure failure) {

            throw new NonRetryableOutboxException("Configuración SUNAT: " + failure.errorCode());

        }

        if (res instanceof SunatDispatchResult.PreTransmissionFailure || res instanceof SunatDispatchResult.ProviderTransientFailure) return false;

        if (res instanceof SunatDispatchResult.UncertainTransport unc) {

            if (unc.transientRetryable()) {

                txService.recordUncertainWithoutEnqueue(inv.getId(), unc, workerId);

                return false;

            }

            txService.applyDispatchOutcome(inv.getId(), res, workerId);

            return true;

        }

        txService.applyDispatchOutcome(inv.getId(), res, workerId);

        return true;

    }



    private boolean handleSummaryPollJob(UUID summaryId) {

        DailySummary summary = summaryRepository.findDetailedById(summaryId).orElse(null);

        if (summary == null || summary.getStatus() == SummaryStatus.ACCEPTED

                || summary.getStatus() == SummaryStatus.REJECTED || summary.getSunatTicket() == null) {

            return true;

        }

        SunatConfig cfg = sunatConfigService.requireActiveSunatConfig(summary.getCompany());

        if (cfg.getEnvironment() != summary.getEnvironment()) {

            throw new NonRetryableOutboxException(

                    "Cambio de ambiente detectado para resumen " + summary.getSummaryCode()

                            + " (" + summary.getEnvironment() + " vs " + cfg.getEnvironment() + ")");

        }

        String solPass = encryptionService.decrypt(cfg.getSolPasswordEncrypted());

        SunatDispatchResult res = sunatGateway.getStatus(

                summary.getSunatTicket(),

                sunatConfigService.resolveBillUrlForEnvironment(summary.getEnvironment()),

                summary.getCompany().getRuc(), cfg.getSolUser(), solPass);

        if (res instanceof SunatDispatchResult.TicketInProcess) {

            return false;

        }

        summaryTxService.applySummaryOutcome(summaryId, res, workerId);

        return !(res instanceof SunatDispatchResult.UncertainTransport unc && unc.transientRetryable());

    }



    private boolean handleVoidPollJob(UUID voidId) {

        VoidCommunication vc = voidRepository.findDetailedById(voidId).orElse(null);

        if (vc == null || vc.getStatus() == SummaryStatus.ACCEPTED

                || vc.getStatus() == SummaryStatus.REJECTED || vc.getSunatTicket() == null) {

            return true;

        }

        SunatConfig cfg = sunatConfigService.requireActiveSunatConfig(vc.getCompany());

        if (cfg.getEnvironment() != vc.getEnvironment()) {

            throw new NonRetryableOutboxException(

                    "Cambio de ambiente detectado para baja " + vc.getVoidCode()

                            + " (" + vc.getEnvironment() + " vs " + cfg.getEnvironment() + ")");

        }

        String solPass = encryptionService.decrypt(cfg.getSolPasswordEncrypted());

        SunatDispatchResult res = sunatGateway.getStatus(

                vc.getSunatTicket(),

                sunatConfigService.resolveBillUrlForEnvironment(vc.getEnvironment()),

                vc.getCompany().getRuc(), cfg.getSolUser(), solPass);

        if (res instanceof SunatDispatchResult.TicketInProcess) {

            return false;

        }

        voidTxService.applyVoidOutcome(voidId, res, workerId);

        return !(res instanceof SunatDispatchResult.UncertainTransport unc && unc.transientRetryable());

    }



    private boolean handleNotifyMs03(UUID invoiceId, UUID jobId) {

        if (!ms03CallbackClient.isEnabled()) {

            return false;

        }

        Invoice inv = invoiceRepository.findById(invoiceId).orElse(null);

        if (inv == null) {

            return true;

        }

        ms03CallbackClient.notifyFiscalStatus(inv, "billing-notify-" + jobId);

        return true;

    }



    private static class NonRetryableOutboxException extends RuntimeException {

        NonRetryableOutboxException(String message) {

            super(message);

        }

    }

}
