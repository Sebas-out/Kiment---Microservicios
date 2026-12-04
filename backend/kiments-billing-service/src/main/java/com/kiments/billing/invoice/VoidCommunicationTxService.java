package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.AuditService;
import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.crypto.SecretEncryptionService;
import com.kiments.billing.crypto.StorageService;
import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.config.*;
import com.kiments.billing.sunat.xml.UblVoidBuilder;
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
 * Componente transaccional dedicado para Comunicaciones de Baja (RA), desacoplado de las
 * llamadas SOAP externas de VoidCommunicationService y OutboxWorker.
 */
@Service
public class VoidCommunicationTxService {

    private static final String VOID_NS = "urn:sunat:names:specification:ubl:peru:schema:xsd:VoidedDocuments-1";

    private final VoidCommunicationRepository voidRepository;
    private final InvoiceRepository invoiceRepository;
    private final SunatConfigService sunatConfigService;
    private final DigitalCertificateRepository certificateRepository;
    private final CertificateValidator certificateValidator;
    private final SecretEncryptionService encryptionService;
    private final StorageService storageService;
    private final UblVoidBuilder ublVoidBuilder;
    private final XmlDigitalSigner xmlSigner;
    private final XmlSchemaValidator xmlSchemaValidator;
    private final ZipPackageService zipService;
    private final OutboxJobRepository outboxRepository;
    private final BranchSecurityService branchSecurity;
    private final AuditService auditService;
    private final BillingProperties properties;

    public VoidCommunicationTxService(VoidCommunicationRepository voidRepository,
                                      InvoiceRepository invoiceRepository,
                                      SunatConfigService sunatConfigService,
                                      DigitalCertificateRepository certificateRepository,
                                      CertificateValidator certificateValidator,
                                      SecretEncryptionService encryptionService,
                                      StorageService storageService,
                                      UblVoidBuilder ublVoidBuilder,
                                      XmlDigitalSigner xmlSigner,
                                      XmlSchemaValidator xmlSchemaValidator,
                                      ZipPackageService zipService,
                                      OutboxJobRepository outboxRepository,
                                      BranchSecurityService branchSecurity,
                                      AuditService auditService,
                                      BillingProperties properties) {
        this.voidRepository = voidRepository;
        this.invoiceRepository = invoiceRepository;
        this.sunatConfigService = sunatConfigService;
        this.certificateRepository = certificateRepository;
        this.certificateValidator = certificateValidator;
        this.encryptionService = encryptionService;
        this.storageService = storageService;
        this.ublVoidBuilder = ublVoidBuilder;
        this.xmlSigner = xmlSigner;
        this.xmlSchemaValidator = xmlSchemaValidator;
        this.zipService = zipService;
        this.outboxRepository = outboxRepository;
        this.branchSecurity = branchSecurity;
        this.auditService = auditService;
        this.properties = properties;
    }

    public record PreparedVoid(
            UUID voidId,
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
    public PreparedVoid prepareVoid(UUID invoiceId, String reason, CurrentUser user) {
        Invoice inv = invoiceRepository.findDetailedById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Comprobante no encontrado"));
        branchSecurity.enforceBranchAccess(inv.getBranchId());

        if (inv.getDocumentType() != InvoiceType.FACTURA) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VOID_RA_ONLY_FOR_FACTURA",
                    "La Comunicación de Baja (RA) solo aplica a Facturas Electrónicas (01) dentro del plazo legal; " +
                    "las Boletas (03) se anulan mediante Resumen Diario (ConditionCode=3) o Nota de Crédito (07).");
        }
        if (!inv.getStatus().isTerminalAccepted()) {
            throw new ApiException(HttpStatus.CONFLICT, "INVOICE_NOT_ACCEPTED_FOR_VOID",
                    "Solo pueden comunicarse de baja facturas en estado ACCEPTED o ACCEPTED_WITH_OBSERVATIONS (actual: " + inv.getStatus() + ")");
        }

        LocalDate today = LocalDate.now(InvoicePersistenceTxService.LIMA_ZONE);
        int maxDays = properties.sunat() != null && properties.sunat().voidDeadlineDays() > 0
                ? properties.sunat().voidDeadlineDays() : 7;
        long ageDays = ChronoUnit.DAYS.between(inv.getIssueDate(), today);
        if (ageDays < 0 || ageDays > maxDays) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VOID_DEADLINE_EXCEEDED",
                    "El plazo máximo de " + maxDays + " días calendario para Comunicación de Baja ha vencido; debe emitir Nota de Crédito (07).");
        }

        var company = inv.getCompany();
        SunatConfig cfg = sunatConfigService.requireActiveSunatConfig(company);
        if (cfg.getEnvironment() != inv.getEnvironment()) {
            throw new ApiException(HttpStatus.CONFLICT, "ENVIRONMENT_MISMATCH_FOR_VOID",
                    "El comprobante pertenece a ambiente " + inv.getEnvironment() + " y la configuración actual apunta a " + cfg.getEnvironment());
        }

        int seq = voidRepository.findMaxDailySequence(company.getId(), inv.getEnvironment(), today) + 1;
        String voidCode = String.format("RA-%s-%05d", today.format(DateTimeFormatter.BASIC_ISO_DATE), seq);

        VoidCommunication vc = new VoidCommunication(
                UUID.randomUUID(), company, inv.getEnvironment(), inv.getIntegrationMode(),
                voidCode, inv.getIssueDate(), today, seq, reason.trim(), user.userId().toString()
        );
        vc.getItems().add(new VoidCommunicationItem(UUID.randomUUID(), vc, inv, 1, reason.trim()));

        byte[] unsignedXml = ublVoidBuilder.buildUnsignedVoidXml(vc);
        DigitalCertificate cert = certificateRepository.findByCompanyIdAndActiveTrue(company.getId()).orElse(null);
        boolean realMode = inv.getIntegrationMode() == IntegrationMode.REAL;
        byte[] finalXml;
        if (cert != null) {
            byte[] pfx = storageService.read(cert.getStorageKey());
            String pass = encryptionService.decrypt(cert.getCertificatePasswordEncrypted());
            var validated = certificateValidator.validateAndLoad(pfx, pass, company.getRuc());
            finalXml = xmlSigner.sign(unsignedXml, validated.privateKey(), validated.certificate()).signedXmlBytes();
        } else if (realMode) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVE_CERTIFICATE_REQUIRED",
                    "Se requiere certificado digital activo para enviar Comunicación de Baja en modo REAL");
        } else {
            finalXml = unsignedXml;
        }

        xmlSchemaValidator.validateSummaryOrVoidStructure(
                finalXml, "VoidedDocuments", VOID_NS, voidCode, realMode);

        String baseName = company.getRuc() + "-" + voidCode;
        var storedXml = storageService.store("voids/" + vc.getId() + "/" + baseName + ".xml", finalXml);
        byte[] zipBytes = zipService.packSingleXml(baseName + ".xml", finalXml);
        var storedZip = storageService.store("voids/" + vc.getId() + "/" + baseName + ".zip", zipBytes);

        vc.setXmlStorageKey(storedXml.storageKey());
        vc.setXmlSha256(storedXml.sha256());
        vc.setZipStorageKey(storedZip.storageKey());
        vc.setZipSha256(storedZip.sha256());
        vc.setStatus(SummaryStatus.PROCESSING);

        inv.setVoidId(vc.getId());
        inv.prepareFiscalVoid(reason.trim());

        voidRepository.saveAndFlush(vc);
        invoiceRepository.saveAndFlush(inv);
        auditService.log("VoidCommunication", vc.getId(), "PREPARE", user.userId().toString(),
                voidCode + " para " + inv.getFullDocumentNumber());

        String solPass = realMode && cfg.getSolPasswordEncrypted() != null
                ? encryptionService.decrypt(cfg.getSolPasswordEncrypted()) : null;

        return new PreparedVoid(
                vc.getId(),
                vc.getEnvironment(),
                vc.getIntegrationMode(),
                baseName + ".zip",
                zipBytes,
                sunatConfigService.resolveBillUrlForEnvironment(vc.getEnvironment()),
                company.getRuc(),
                cfg.getSolUser(),
                solPass
        );
    }

    @Transactional
    public InvoiceDtos.VoidCommunicationResponse applyVoidOutcome(UUID voidId, SunatDispatchResult result, String actorId) {
        VoidCommunication vc = voidRepository.findDetailedById(voidId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "VOID_NOT_FOUND", "Comunicación de baja no encontrada"));
        if(vc.getStatus()==SummaryStatus.ACCEPTED || vc.getStatus()==SummaryStatus.REJECTED)return toResponse(vc);
        List<Invoice> invoices = vc.getItems().stream().map(VoidCommunicationItem::getInvoice).toList();

        switch (result) {
            case SunatDispatchResult.TicketReceived ticket -> {
                vc.setSunatTicket(ticket.ticket());
                vc.setStatus(SummaryStatus.TICKET_RECEIVED);
                outboxRepository.save(new OutboxJob(
                        UUID.randomUUID(), "POLL_VOID_TICKET", "VOID", vc.getId(),
                        null, 6, Instant.now().plusSeconds(10)
                ));
            }
            case SunatDispatchResult.Accepted accepted -> {
                var cdrStored = storageService.store(
                        "voids/" + vc.getId() + "/R-" + vc.getVoidCode() + ".zip", accepted.cdrZipBytes());
                vc.setCdrStorageKey(cdrStored.storageKey());
                vc.setCdrSha256(cdrStored.sha256());
                vc.setSunatResponseCode(accepted.responseCode());
                vc.setSunatDescription(accepted.description());
                vc.setStatus(SummaryStatus.ACCEPTED);
                for (Invoice inv : invoices) {
                    inv.transitionTo(InvoiceStatus.VOIDED);
                }
            }
            case SunatDispatchResult.SimulatedAccepted sim -> {
                vc.setSunatResponseCode("SIM-0");
                vc.setSunatDescription(sim.detail());
                vc.setStatus(SummaryStatus.ACCEPTED);
                for (Invoice inv : invoices) {
                    inv.transitionTo(InvoiceStatus.VOIDED);
                }
            }
            case SunatDispatchResult.Rejected rej -> {
                if (rej.cdrZipBytes() != null) {
                    var cdrStored = storageService.store(
                            "voids/" + vc.getId() + "/R-" + vc.getVoidCode() + ".zip", rej.cdrZipBytes());
                    vc.setCdrStorageKey(cdrStored.storageKey());
                    vc.setCdrSha256(cdrStored.sha256());
                }
                vc.setSunatResponseCode(rej.errorCode());
                vc.setSunatDescription(rej.description());
                vc.setStatus(SummaryStatus.REJECTED);
                for (Invoice inv : invoices) {
                    inv.rejectFiscalVoid();
                }
            }
            case SunatDispatchResult.TicketInProcess inProc -> {
                vc.setSunatResponseCode(inProc.statusCode());
                vc.setSunatDescription(inProc.detail());
            }
            case SunatDispatchResult.PreTransmissionFailure failure -> throw new IllegalStateException("SUNAT_PRE_TRANSMISSION: " + failure.errorCode());
            case SunatDispatchResult.ProviderTransientFailure failure -> throw new IllegalStateException("SUNAT_TRANSIENT: " + failure.errorCode());
            case SunatDispatchResult.ConfigurationFailure failure -> throw new IllegalStateException("SUNAT_CONFIGURATION: " + failure.errorCode());
            case SunatDispatchResult.UncertainTransport unc -> {
                vc.setSunatResponseCode(unc.errorCode());
                vc.setSunatDescription(unc.detail());
                vc.setStatus(SummaryStatus.UNKNOWN);
                for (Invoice inv : invoices) {
                    // Keep VOID_PENDING: an uncertain fiscal void is not an emission retry.
                }
            }
        }

        voidRepository.saveAndFlush(vc);
        invoiceRepository.saveAll(invoices);
        if (vc.getStatus()==SummaryStatus.ACCEPTED || vc.getStatus()==SummaryStatus.REJECTED) {
            for(Invoice invoice:invoices)outboxRepository.save(new OutboxJob(UUID.randomUUID(),"NOTIFY_MS03_STATUS","INVOICE",invoice.getId(),"{}",6,Instant.now()));
        }
        auditService.log("VoidCommunication", vc.getId(), "OUTCOME", actorId,
                "status=" + vc.getStatus() + " ticket=" + vc.getSunatTicket());
        return toResponse(vc);
    }

    @Transactional(readOnly = true)
    public InvoiceDtos.VoidCommunicationResponse getById(UUID id) {
        return toResponse(voidRepository.findDetailedById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "VOID_NOT_FOUND", "Comunicación de baja no encontrada")));
    }

    public static InvoiceDtos.VoidCommunicationResponse toResponse(VoidCommunication vc) {
        return new InvoiceDtos.VoidCommunicationResponse(
                vc.getId(),
                vc.getVoidCode(),
                vc.getEnvironment(),
                vc.getIntegrationMode(),
                vc.getReferenceDate(),
                vc.getIssueDate(),
                vc.getReason(),
                vc.getStatus(),
                vc.getSunatTicket(),
                vc.getSunatResponseCode(),
                vc.getSunatDescription(),
                vc.getItems().stream().map(i -> i.getInvoice().getId()).toList(),
                vc.getCreatedAt(),
                vc.getUpdatedAt()
        );
    }
}
