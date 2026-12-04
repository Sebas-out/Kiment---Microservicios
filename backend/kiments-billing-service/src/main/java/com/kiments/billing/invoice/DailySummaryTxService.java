package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.AuditService;
import com.kiments.billing.company.Company;
import com.kiments.billing.company.CompanyService;
import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.crypto.SecretEncryptionService;
import com.kiments.billing.crypto.StorageService;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.config.*;
import com.kiments.billing.sunat.xml.UblSummaryBuilder;
import com.kiments.billing.sunat.xml.XmlDigitalSigner;
import com.kiments.billing.sunat.xml.XmlSchemaValidator;
import com.kiments.billing.sunat.xml.ZipPackageService;
import com.kiments.billing.worker.OutboxJob;
import com.kiments.billing.worker.OutboxJobRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Componente transaccional dedicado para Resúmenes Diarios (RC), desacoplado de las
 * llamadas SOAP externas de DailySummaryService y OutboxWorker.
 */
@Service
public class DailySummaryTxService {

    private static final String SUMMARY_NS = "urn:sunat:names:specification:ubl:peru:schema:xsd:SummaryDocuments-1";

    private final DailySummaryRepository summaryRepository;
    private final InvoiceRepository invoiceRepository;
    private final CompanyService companyService;
    private final SunatConfigService sunatConfigService;
    private final DigitalCertificateRepository certificateRepository;
    private final CertificateValidator certificateValidator;
    private final SecretEncryptionService encryptionService;
    private final StorageService storageService;
    private final UblSummaryBuilder ublSummaryBuilder;
    private final XmlDigitalSigner xmlSigner;
    private final XmlSchemaValidator xmlSchemaValidator;
    private final ZipPackageService zipService;
    private final OutboxJobRepository outboxRepository;
    private final AuditService auditService;
    private final BillingProperties properties;

    public DailySummaryTxService(DailySummaryRepository summaryRepository,
                                 InvoiceRepository invoiceRepository,
                                 CompanyService companyService,
                                 SunatConfigService sunatConfigService,
                                 DigitalCertificateRepository certificateRepository,
                                 CertificateValidator certificateValidator,
                                 SecretEncryptionService encryptionService,
                                 StorageService storageService,
                                 UblSummaryBuilder ublSummaryBuilder,
                                 XmlDigitalSigner xmlSigner,
                                 XmlSchemaValidator xmlSchemaValidator,
                                 ZipPackageService zipService,
                                 OutboxJobRepository outboxRepository,
                                 AuditService auditService,
                                 BillingProperties properties) {
        this.summaryRepository = summaryRepository;
        this.invoiceRepository = invoiceRepository;
        this.companyService = companyService;
        this.sunatConfigService = sunatConfigService;
        this.certificateRepository = certificateRepository;
        this.certificateValidator = certificateValidator;
        this.encryptionService = encryptionService;
        this.storageService = storageService;
        this.ublSummaryBuilder = ublSummaryBuilder;
        this.xmlSigner = xmlSigner;
        this.xmlSchemaValidator = xmlSchemaValidator;
        this.zipService = zipService;
        this.outboxRepository = outboxRepository;
        this.auditService = auditService;
        this.properties = properties;
    }

    public record PreparedSummary(
            UUID summaryId,
            SunatEnvironment environment,
            IntegrationMode integrationMode,
            String zipFileName,
            byte[] zipBytes,
            String billEndpointUrl,
            String ruc,
            String solUser,
            String solPassword
    ) {}

    @Transactional
    public PreparedSummary prepareDailySummary(LocalDate referenceDate, CurrentUser user) {
        Company company = companyService.requirePrimaryEntity();
        SunatConfig cfg = sunatConfigService.requireActiveSunatConfig(company);
        LocalDate issueDate = LocalDate.now(InvoicePersistenceTxService.LIMA_ZONE);

        int maxDays = properties.sunat() != null && properties.sunat().summaryDeadlineDays() > 0
                ? properties.sunat().summaryDeadlineDays() : 7;
        long daysBetween = ChronoUnit.DAYS.between(referenceDate, issueDate);
        if (daysBetween < 0 || daysBetween > maxDays) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SUMMARY_DEADLINE_EXCEEDED",
                    "La fecha de referencia debe estar dentro de los " + maxDays + " días calendario permitidos por SUNAT");
        }

        List<Invoice> boletas = invoiceRepository.findPendingBoletasForSummary(
                company.getId(), cfg.getEnvironment(), BoletaDispatchMode.RESUMEN_DIARIO, referenceDate);
        if (boletas.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NO_PENDING_BOLETAS_FOR_SUMMARY",
                    "No existen boletas pendientes de resumen diario para la fecha " + referenceDate);
        }

        return buildSummary(company,cfg,referenceDate,issueDate,boletas,user,false,null);
    }

    @Transactional
    public PreparedSummary prepareBoletaVoid(UUID invoiceId,String reason,CurrentUser user) {
        Invoice invoice=invoiceRepository.findLockedById(invoiceId).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"INVOICE_NOT_FOUND","Comprobante no encontrado"));
        if(invoice.getDocumentType()!=InvoiceType.BOLETA || !invoice.getStatus().isTerminalAccepted())throw new ApiException(HttpStatus.CONFLICT,"INVOICE_NOT_ACCEPTED_FOR_VOID","Se requiere una boleta aceptada.");
        if(!user.isAdmin() && !java.util.Objects.equals(user.branchId(),invoice.getBranchId()))throw new ApiException(HttpStatus.FORBIDDEN,"BRANCH_ACCESS_DENIED","Sucursal no autorizada.");
        Company company=invoice.getCompany();SunatConfig cfg=sunatConfigService.requireActiveSunatConfig(company);
        if(cfg.getEnvironment()!=invoice.getEnvironment())throw new ApiException(HttpStatus.CONFLICT,"ENVIRONMENT_MISMATCH_FOR_VOID","La configuración activa debe coincidir con el ambiente del comprobante.");
        LocalDate today=LocalDate.now(InvoicePersistenceTxService.LIMA_ZONE);
        LocalDate accepted=invoice.getAcceptedAt()!=null?invoice.getAcceptedAt().atZone(InvoicePersistenceTxService.LIMA_ZONE).toLocalDate():invoice.getIssueDate();
        long age=ChronoUnit.DAYS.between(accepted,today);
        int limit=properties.sunat()!=null?properties.sunat().effectiveVoidDeadlineDays():7;
        if(age<0||age>limit)throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,"VOID_DEADLINE_EXCEEDED","La baja está fuera de plazo; corresponde evaluar una nota de crédito.");
        return buildSummary(company,cfg,invoice.getIssueDate(),today,List.of(invoice),user,true,reason);
    }

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
    private PreparedSummary buildSummary(Company company,SunatConfig cfg,LocalDate referenceDate,LocalDate issueDate,
            List<Invoice> boletas,CurrentUser user,boolean voiding,String reason) {
        entityManager.lock(company,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        IntegrationMode mode=voiding?boletas.getFirst().getIntegrationMode():cfg.getIntegrationMode();
        if(voiding && !company.getRuc().equals(boletas.getFirst().getIssuerRuc()))throw new ApiException(HttpStatus.CONFLICT,"ISSUER_CHANGED","El RUC actual no coincide con el emisor original.");
        int seq = summaryRepository.findMaxDailySequence(company.getId(), cfg.getEnvironment(), issueDate) + 1;
        String summaryCode = String.format("RC-%s-%05d", issueDate.format(DateTimeFormatter.BASIC_ISO_DATE), seq);

        DailySummary summary = new DailySummary(
                UUID.randomUUID(), company, cfg.getEnvironment(), mode,
                summaryCode, referenceDate, issueDate, seq, user.userId().toString()
        );

        for (int i = 0; i < boletas.size(); i++) {
            Invoice boleta = boletas.get(i);
            summary.getItems().add(new DailySummaryItem(UUID.randomUUID(), summary, boleta, i + 1, voiding ? "3" : "1"));
            boleta.setSummaryId(summary.getId());
            if(voiding)boleta.prepareFiscalVoid(reason.trim());else boleta.transitionTo(InvoiceStatus.PROCESSING);
        }

        byte[] unsignedXml = ublSummaryBuilder.buildUnsignedSummaryXml(summary);
        DigitalCertificate cert = certificateRepository.findByCompanyIdAndActiveTrue(company.getId()).orElse(null);
        byte[] finalXml;
        boolean realMode = mode == IntegrationMode.REAL;
        if (cert != null) {
            byte[] pfx = storageService.read(cert.getStorageKey());
            String pass = encryptionService.decrypt(cert.getCertificatePasswordEncrypted());
            var vc = certificateValidator.validateAndLoad(pfx, pass, company.getRuc());
            finalXml = xmlSigner.sign(unsignedXml, vc.privateKey(), vc.certificate()).signedXmlBytes();
        } else if (realMode) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVE_CERTIFICATE_REQUIRED",
                    "Se requiere certificado digital activo para enviar Resumen Diario en modo REAL");
        } else {
            finalXml = unsignedXml;
        }

        xmlSchemaValidator.validateSummaryOrVoidStructure(
                finalXml, "SummaryDocuments", SUMMARY_NS, summaryCode, realMode);

        String baseName = company.getRuc() + "-" + summaryCode;
        var storedXml = storageService.store("summaries/" + summary.getId() + "/" + baseName + ".xml", finalXml);
        byte[] zipBytes = zipService.packSingleXml(baseName + ".xml", finalXml);
        var storedZip = storageService.store("summaries/" + summary.getId() + "/" + baseName + ".zip", zipBytes);

        summary.setXmlStorageKey(storedXml.storageKey());
        summary.setXmlSha256(storedXml.sha256());
        summary.setZipStorageKey(storedZip.storageKey());
        summary.setZipSha256(storedZip.sha256());
        summary.setStatus(SummaryStatus.PROCESSING);

        summaryRepository.saveAndFlush(summary);
        invoiceRepository.saveAll(boletas);
        auditService.log("DailySummary", summary.getId(), "PREPARE", user.userId().toString(),
                summaryCode + " con " + boletas.size() + " boleta(s)");

        String solPass = realMode && cfg.getSolPasswordEncrypted() != null
                ? encryptionService.decrypt(cfg.getSolPasswordEncrypted()) : null;

        return new PreparedSummary(
                summary.getId(),
                summary.getEnvironment(),
                summary.getIntegrationMode(),
                baseName + ".zip",
                zipBytes,
                sunatConfigService.resolveBillUrlForEnvironment(summary.getEnvironment()),
                company.getRuc(),
                cfg.getSolUser(),
                solPass
        );
    }

    @Transactional
    public InvoiceDtos.DailySummaryResponse applySummaryOutcome(UUID summaryId, SunatDispatchResult result, String actorId) {
        DailySummary summary = summaryRepository.findDetailedById(summaryId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SUMMARY_NOT_FOUND", "Resumen diario no encontrado"));
        if(summary.getStatus()==SummaryStatus.ACCEPTED || summary.getStatus()==SummaryStatus.REJECTED)return toResponse(summary);
        List<Invoice> boletas = summary.getItems().stream().map(DailySummaryItem::getInvoice).toList();
        boolean voiding=summary.getItems().stream().allMatch(item->"3".equals(item.getStatusCode()));

        switch (result) {
            case SunatDispatchResult.TicketReceived ticket -> {
                summary.setSunatTicket(ticket.ticket());
                summary.setStatus(SummaryStatus.TICKET_RECEIVED);
                for (Invoice b : boletas) {
                    b.setSunatTicket(ticket.ticket());
                    if(!voiding)b.transitionTo(InvoiceStatus.SENT_PENDING_TICKET);
                }
                outboxRepository.save(new OutboxJob(
                        UUID.randomUUID(), "POLL_SUMMARY_TICKET", "SUMMARY", summary.getId(),
                        null, 6, Instant.now().plusSeconds(10)
                ));
            }
            case SunatDispatchResult.Accepted accepted -> {
                var cdrStored = storageService.store(
                        "summaries/" + summary.getId() + "/R-" + summary.getSummaryCode() + ".zip",
                        accepted.cdrZipBytes());
                summary.setCdrStorageKey(cdrStored.storageKey());
                summary.setCdrSha256(cdrStored.sha256());
                summary.setSunatResponseCode(accepted.responseCode());
                summary.setSunatDescription(accepted.description());
                summary.setStatus(SummaryStatus.ACCEPTED);
                for (Invoice b : boletas) {
                    if(!voiding)b.setCdrStorageKey(cdrStored.storageKey());
                    if(!voiding)b.setCdrSha256(cdrStored.sha256());
                    if(!voiding)b.setSunatResponseCode(accepted.responseCode());
                    if(!voiding)b.setSunatDescription(accepted.description());
                    if(voiding)b.transitionTo(InvoiceStatus.VOIDED);else b.transitionTo(accepted.hasObservations()
                            ? InvoiceStatus.ACCEPTED_WITH_OBSERVATIONS : InvoiceStatus.ACCEPTED);
                }
            }
            case SunatDispatchResult.SimulatedAccepted sim -> {
                summary.setSunatResponseCode("SIM-0");
                summary.setSunatDescription(sim.detail());
                summary.setStatus(SummaryStatus.ACCEPTED);
                for (Invoice b : boletas) {
                    if(!voiding)b.setSunatResponseCode("SIM-0");
                    if(!voiding)b.setSunatDescription(sim.detail());
                    if(voiding)b.transitionTo(InvoiceStatus.VOIDED);else b.transitionTo(InvoiceStatus.ACCEPTED);
                }
            }
            case SunatDispatchResult.Rejected rej -> {
                if (rej.cdrZipBytes() != null) {
                    var cdrStored = storageService.store(
                            "summaries/" + summary.getId() + "/R-" + summary.getSummaryCode() + ".zip",
                            rej.cdrZipBytes());
                    summary.setCdrStorageKey(cdrStored.storageKey());
                    summary.setCdrSha256(cdrStored.sha256());
                }
                summary.setSunatResponseCode(rej.errorCode());
                summary.setSunatDescription(rej.description());
                summary.setStatus(SummaryStatus.REJECTED);
                for (Invoice b : boletas) {
                    if(!voiding)b.setSunatResponseCode(rej.errorCode());
                    if(!voiding)b.setSunatDescription(rej.description());
                    if(voiding)b.rejectFiscalVoid();else b.transitionTo(InvoiceStatus.REJECTED);
                }
            }
            case SunatDispatchResult.TicketInProcess inProc -> {
                summary.setSunatResponseCode(inProc.statusCode());
                summary.setSunatDescription(inProc.detail());
            }
            case SunatDispatchResult.PreTransmissionFailure failure -> throw new IllegalStateException("SUNAT_PRE_TRANSMISSION: " + failure.errorCode());
            case SunatDispatchResult.ProviderTransientFailure failure -> throw new IllegalStateException("SUNAT_TRANSIENT: " + failure.errorCode());
            case SunatDispatchResult.ConfigurationFailure failure -> throw new IllegalStateException("SUNAT_CONFIGURATION: " + failure.errorCode());
            case SunatDispatchResult.UncertainTransport unc -> {
                summary.setSunatResponseCode(unc.errorCode());
                summary.setSunatDescription(unc.detail());
                summary.setStatus(SummaryStatus.UNKNOWN);
                for (Invoice b : boletas) {
                    b.setSunatResponseCode(unc.errorCode());
                    b.setSunatDescription(unc.detail());
                    if(!voiding)b.transitionTo(InvoiceStatus.UNKNOWN);
                }
            }
        }

        summaryRepository.saveAndFlush(summary);
        invoiceRepository.saveAll(boletas);
        if (summary.getStatus()==SummaryStatus.ACCEPTED || summary.getStatus()==SummaryStatus.REJECTED) {
            for(Invoice invoice:boletas)outboxRepository.save(new OutboxJob(UUID.randomUUID(),"NOTIFY_MS03_STATUS","INVOICE",invoice.getId(),"{}",6,Instant.now()));
        }
        auditService.log("DailySummary", summary.getId(), "OUTCOME", actorId,
                "status=" + summary.getStatus() + " ticket=" + summary.getSunatTicket());
        return toResponse(summary);
    }

    @Transactional(readOnly = true)
    public InvoiceDtos.DailySummaryResponse getById(UUID id) {
        return toResponse(summaryRepository.findDetailedById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SUMMARY_NOT_FOUND", "Resumen diario no encontrado")));
    }

    public static InvoiceDtos.DailySummaryResponse toResponse(DailySummary s) {
        List<UUID> ids = s.getItems().stream().map(i -> i.getInvoice().getId()).toList();
        return new InvoiceDtos.DailySummaryResponse(
                s.getId(),
                s.getSummaryCode(),
                s.getEnvironment(),
                s.getIntegrationMode(),
                s.getReferenceDate(),
                s.getIssueDate(),
                s.getStatus(),
                s.getSunatTicket(),
                s.getSunatResponseCode(),
                s.getSunatDescription(),
                ids,
                s.getCreatedAt(),
                s.getUpdatedAt()
        );
    }
}
