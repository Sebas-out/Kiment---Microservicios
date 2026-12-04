package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.AuditService;
import com.kiments.billing.common.IdempotencyRecord;
import com.kiments.billing.common.IdempotencyService;
import com.kiments.billing.common.MoneyCalculator;
import com.kiments.billing.company.BranchFiscalSetting;
import com.kiments.billing.company.BranchFiscalSettingRepository;
import com.kiments.billing.company.Company;
import com.kiments.billing.company.CompanyService;
import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.crypto.SecretEncryptionService;
import com.kiments.billing.crypto.StorageService;
import com.kiments.billing.integration.Ms03CallbackClient;
import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.series.FiscalSeriesService;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.config.*;
import com.kiments.billing.sunat.xml.QrCodeService;
import com.kiments.billing.sunat.xml.UblInvoiceBuilder;
import com.kiments.billing.sunat.xml.XmlDigitalSigner;
import com.kiments.billing.sunat.xml.XmlSchemaValidator;
import com.kiments.billing.sunat.xml.ZipPackageService;
import com.kiments.billing.worker.OutboxJob;
import com.kiments.billing.worker.OutboxJobRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.*;

/**
 * Componente transaccional desacoplado que ejecuta las transacciones cortas de BD:
 * - Tx1: validación, congelamiento de snapshot fiscal, asignación atómica de correlativo, firma XML y persistencia.
 * - Tx2: actualización de resultado SUNAT, almacenamiento de CDR y generación de trabajos de outbox.
 * Nunca mantiene transacciones abiertas durante llamadas HTTP/SOAP a SUNAT.
 */
@Service
public class InvoicePersistenceTxService {

    public static final ZoneId LIMA_ZONE = ZoneId.of("America/Lima");
    private static final String OP_EMIT = "INVOICE_EMIT";

    private final InvoiceRepository invoiceRepository;
    private final CompanyService companyService;
    private final BranchFiscalSettingRepository branchSettingRepository;
    private final SunatConfigService sunatConfigService;
    private final DigitalCertificateRepository certificateRepository;
    private final FiscalSeriesService seriesService;
    private final CertificateValidator certificateValidator;
    private final SecretEncryptionService encryptionService;
    private final StorageService storageService;
    private final UblInvoiceBuilder ublInvoiceBuilder;
    private final XmlDigitalSigner xmlSigner;
    private final XmlSchemaValidator xmlSchemaValidator;
    private final ZipPackageService zipService;
    private final QrCodeService qrCodeService;
    private final IdempotencyService idempotencyService;
    private final OutboxJobRepository outboxRepository;
    private final AuditService auditService;
    private final BranchSecurityService branchSecurity;
    private final InvoiceMapper mapper;
    private final BillingProperties properties;
    private final Ms03CallbackClient ms03CallbackClient;

    public InvoicePersistenceTxService(InvoiceRepository invoiceRepository,
                                       CompanyService companyService,
                                       BranchFiscalSettingRepository branchSettingRepository,
                                       SunatConfigService sunatConfigService,
                                       DigitalCertificateRepository certificateRepository,
                                       FiscalSeriesService seriesService,
                                       CertificateValidator certificateValidator,
                                       SecretEncryptionService encryptionService,
                                       StorageService storageService,
                                       UblInvoiceBuilder ublInvoiceBuilder,
                                       XmlDigitalSigner xmlSigner,
                                       XmlSchemaValidator xmlSchemaValidator,
                                       ZipPackageService zipService,
                                       QrCodeService qrCodeService,
                                       IdempotencyService idempotencyService,
                                       OutboxJobRepository outboxRepository,
                                       AuditService auditService,
                                       BranchSecurityService branchSecurity,
                                       InvoiceMapper mapper,
                                       BillingProperties properties,
                                       Ms03CallbackClient ms03CallbackClient) {
        this.invoiceRepository = invoiceRepository;
        this.companyService = companyService;
        this.branchSettingRepository = branchSettingRepository;
        this.sunatConfigService = sunatConfigService;
        this.certificateRepository = certificateRepository;
        this.seriesService = seriesService;
        this.certificateValidator = certificateValidator;
        this.encryptionService = encryptionService;
        this.storageService = storageService;
        this.ublInvoiceBuilder = ublInvoiceBuilder;
        this.xmlSigner = xmlSigner;
        this.xmlSchemaValidator = xmlSchemaValidator;
        this.zipService = zipService;
        this.qrCodeService = qrCodeService;
        this.idempotencyService = idempotencyService;
        this.outboxRepository = outboxRepository;
        this.auditService = auditService;
        this.branchSecurity = branchSecurity;
        this.mapper = mapper;
        this.properties = properties;
        this.ms03CallbackClient = ms03CallbackClient;
    }

    public record PreparedEmission(
            boolean replayFromIdempotency,
            InvoiceDtos.InvoiceResponse cachedResponse,
            UUID invoiceId,
            String zipFileName,
            byte[] zipBytes,
            String billEndpointUrl,
            String solUser,
            String solPassword,
            boolean asyncDispatch
    ) {}

    @Transactional
    public PreparedEmission prepareEmission(InvoiceDtos.EmitInvoiceRequest request, String idempotencyKey, CurrentUser user) {
        branchSecurity.resolveBranchScope(request.branchId());

        String reqHash = idempotencyService.computeHash(request);
        Optional<IdempotencyRecord> existingIdem = idempotencyService.find(idempotencyKey, OP_EMIT);
        if (existingIdem.isPresent()) {
            idempotencyService.validateNotConflicting(existingIdem.get(), reqHash);
            UUID existingInvoiceId = UUID.fromString(existingIdem.get().getResourceId());
            Invoice existingInv = invoiceRepository.findDetailedById(existingInvoiceId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Comprobante no encontrado"));
            return new PreparedEmission(true, mapper.toResponse(existingInv), existingInv.getId(),
                    null, null, null, null, null, false);
        }

        // Evitar múltiples emisiones activas incompatibles sobre el mismo saleId
        Optional<Invoice> activeForSale = invoiceRepository.findActiveBySaleId(request.saleId());
        if (activeForSale.isPresent()) {
            Invoice existing = activeForSale.get();
            throw new ApiException(HttpStatus.CONFLICT, "SALE_ALREADY_HAS_ACTIVE_INVOICE",
                    "La venta " + request.saleId() + " ya tiene el comprobante fiscal "
                            + existing.getFullDocumentNumber() + " en estado " + existing.getStatus());
        }

        Company company = companyService.requirePrimaryEntity();
        if (!company.isElectronicEnabled()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPANY_ELECTRONIC_DISABLED",
                    "La facturación electrónica de la empresa está deshabilitada");
        }

        BranchFiscalSetting branchSetting = branchSettingRepository.findByBranchId(request.branchId())
                .orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BRANCH_FISCAL_SETTING_REQUIRED",
                        "La sucursal " + request.branchId() + " no tiene asignación fiscal configurada en MS-04"));
        if (!branchSetting.isBillingEnabled()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BRANCH_BILLING_DISABLED",
                    "La sucursal está deshabilitada para emitir comprobantes fiscales");
        }

        SunatConfig sunatConfig = sunatConfigService.requireActiveSunatConfig(company);
        if (!sunatConfig.isEnabled()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SUNAT_CONFIG_DISABLED",
                    "La configuración SUNAT se encuentra desactivada");
        }

        validateScopeAndAmounts(request, sunatConfig);

        // Validar certificado y credenciales SOL
        DigitalCertificate activeCert = certificateRepository.findByCompanyIdAndActiveTrue(company.getId()).orElse(null);
        String solPassword = null;
        if (sunatConfig.getIntegrationMode() == IntegrationMode.REAL) {
            if (activeCert == null || !activeCert.getValidUntil().isAfter(Instant.now())) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVE_CERTIFICATE_REQUIRED",
                        "Se requiere un certificado digital activo y vigente para modo REAL");
            }
            if (sunatConfig.getSolUser() == null || sunatConfig.getSolUser().isBlank()
                    || sunatConfig.getSolPasswordEncrypted() == null) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SOL_CREDENTIALS_REQUIRED",
                        "Se requiere usuario y clave SOL configurados para modo REAL");
            }
            solPassword = encryptionService.decrypt(sunatConfig.getSolPasswordEncrypted());
        }

        // Calcular líneas y totales fiscales con BigDecimal sin alterar el total comercial
        boolean pricesIncludeIgv = request.pricesIncludeIgv() == null || request.pricesIncludeIgv();
        BigDecimal igvRate = sunatConfig.getIgvRate();
        BigDecimal factor = MoneyCalculator.igvFactor(igvRate);

        List<ComputedLine> computedLines = new ArrayList<>();
        BigDecimal sumTaxable = MoneyCalculator.ZERO;
        BigDecimal sumIgv = MoneyCalculator.ZERO;
        BigDecimal sumDiscount = MoneyCalculator.ZERO;
        BigDecimal sumTotal = MoneyCalculator.ZERO;

        for (int i = 0; i < request.items().size(); i++) {
            InvoiceDtos.EmitItemRequest item = request.items().get(i);
            String affCode = item.taxAffectionCode() != null && !item.taxAffectionCode().isBlank()
                    ? item.taxAffectionCode().trim() : "10";
            if (!"10".equals(affCode)) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "UNSUPPORTED_TAX_AFFECTION",
                        "El MVP solo soporta operaciones gravadas (Catálogo 07 código '10'); recibido: " + affCode);
            }

            BigDecimal lineDiscount = MoneyCalculator.scale2(item.discountAmount());
            BigDecimal rawLineGross = MoneyCalculator.scale2(item.unitPrice().multiply(item.quantity()));
            BigDecimal lineTotalInclIgv;
            BigDecimal lineTaxable;
            BigDecimal lineIgv;
            BigDecimal unitInclIgv;
            BigDecimal unitExclIgv;

            if (pricesIncludeIgv) {
                BigDecimal computedTotal = rawLineGross.subtract(lineDiscount);
                if (item.lineTotal() != null && MoneyCalculator.scale2(item.lineTotal()).compareTo(computedTotal) != 0) {
                    throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "LINE_TOTAL_MISMATCH",
                            "El total de la línea " + (i + 1) + " no cuadra con precio * cantidad - descuento");
                }
                lineTotalInclIgv = computedTotal;
                lineTaxable = lineTotalInclIgv.divide(factor, MoneyCalculator.MONEY_SCALE, RoundingMode.HALF_UP);
                lineIgv = lineTotalInclIgv.subtract(lineTaxable);
                unitInclIgv = item.unitPrice().setScale(4, RoundingMode.HALF_UP);
                unitExclIgv = item.unitPrice().divide(factor, MoneyCalculator.UNIT_VALUE_SCALE, RoundingMode.HALF_UP);
            } else {
                lineTaxable = rawLineGross.subtract(lineDiscount);
                lineIgv = MoneyCalculator.scale2(lineTaxable.multiply(igvRate.divide(MoneyCalculator.HUNDRED, 6, RoundingMode.HALF_UP)));
                lineTotalInclIgv = lineTaxable.add(lineIgv);
                if (item.lineTotal() != null && MoneyCalculator.scale2(item.lineTotal()).compareTo(lineTotalInclIgv) != 0) {
                    throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "LINE_TOTAL_MISMATCH",
                            "El total de la línea " + (i + 1) + " no cuadra con la base imponible + IGV");
                }
                unitExclIgv = MoneyCalculator.scale6(item.unitPrice());
                unitInclIgv = item.unitPrice().multiply(factor).setScale(4, RoundingMode.HALF_UP);
            }

            if (lineTotalInclIgv.compareTo(BigDecimal.ZERO) < 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "NEGATIVE_LINE_TOTAL",
                        "El importe neto de la línea " + (i + 1) + " no puede ser negativo");
            }

            sumTaxable = sumTaxable.add(lineTaxable);
            sumIgv = sumIgv.add(lineIgv);
            sumDiscount = sumDiscount.add(lineDiscount);
            sumTotal = sumTotal.add(lineTotalInclIgv);

            computedLines.add(new ComputedLine(
                    i + 1, item.productId(), item.variantId(), item.sku().trim(), item.description().trim(),
                    item.unitCode() != null && !item.unitCode().isBlank() ? item.unitCode().trim().toUpperCase(Locale.ROOT) : "NIU",
                    item.quantity(), affCode, unitInclIgv, unitExclIgv, lineTaxable, lineDiscount, lineIgv, lineTotalInclIgv
            ));
        }

        if (request.expectedTotal() != null && MoneyCalculator.scale2(request.expectedTotal()).compareTo(sumTotal) != 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMERCIAL_TOTALS_MISMATCH",
                    "El total comercial esperado (" + request.expectedTotal() + ") no coincide con la suma de líneas (" + sumTotal + ")");
        }

        ZoneId lima = LIMA_ZONE;
        LocalDate issueDate = LocalDate.now(lima);
        LocalTime issueTime = LocalTime.now(lima).withNano(0);

        PaymentCondition paymentCondition = request.paymentCondition() != null
                ? request.paymentCondition() : PaymentCondition.CONTADO;
        validateCustomerAndPayment(request, sumTotal, issueDate, paymentCondition);

        // Asignar correlativo atómico bajo bloqueo pesimista
        var allocated = seriesService.allocateNextCorrelative(
                company.getId(),
                sunatConfig.getEnvironment(),
                request.documentType().getSeriesDocType(),
                request.seriesCode()
        );

        String effectiveAddress = branchSetting.getFiscalAddress() != null
                ? branchSetting.getFiscalAddress() : company.getFiscalAddress();
        String effectiveUbigeo = branchSetting.getUbigeo() != null
                ? branchSetting.getUbigeo() : company.getUbigeo();

        String normalizedCustName = normalizeCustomerName(request.customer());
        String normalizedCustDocNum = normalizeCustomerDocNum(request.customer());

        Invoice invoice = new Invoice(
                UUID.randomUUID(),
                request.saleId(),
                request.originSaleDocumentNumber(),
                request.branchId(),
                company,
                company.getRuc(),
                company.getBusinessName(),
                company.getTradeName(),
                branchSetting.getSunatEstablishmentCode(),
                effectiveAddress,
                effectiveUbigeo,
                sunatConfig.getEnvironment(),
                sunatConfig.getIntegrationMode(),
                request.documentType() == InvoiceType.FACTURA ? BoletaDispatchMode.INDIVIDUAL : sunatConfig.getBoletaDispatchMode(),
                request.documentType(),
                allocated.series(),
                allocated.correlativeNumber(),
                allocated.fullDocumentNumber(),
                issueDate,
                issueTime,
                "PEN",
                "0101",
                paymentCondition,
                paymentCondition == PaymentCondition.CREDITO
                        ? MoneyCalculator.scale2(request.creditPendingAmount() != null ? request.creditPendingAmount() : sumTotal)
                        : null,
                request.customer().documentType(),
                normalizedCustDocNum,
                normalizedCustName,
                request.customer().address() != null && !request.customer().address().isBlank()
                        ? request.customer().address().trim() : null,
                request.customer().email() != null && !request.customer().email().isBlank()
                        ? request.customer().email().trim() : null,
                igvRate,
                sumTaxable,
                MoneyCalculator.ZERO,
                MoneyCalculator.ZERO,
                sumDiscount,
                sumIgv,
                sumTotal,
                MoneyCalculator.amountInWordsPen(sumTotal),
                user.userId().toString()
        );

        for (ComputedLine cl : computedLines) {
            invoice.getLines().add(new InvoiceLine(
                    UUID.randomUUID(), invoice, cl.lineNumber(), cl.productId(), cl.variantId(),
                    cl.sku(), cl.description(), cl.unitCode(), cl.quantity(), cl.affectionCode(),
                    cl.unitInclIgv(), cl.unitExclIgv(), cl.taxable(), cl.discount(), cl.igv(), cl.total()
            ));
        }

        if (paymentCondition == PaymentCondition.CREDITO && request.installments() != null) {
            for (int i = 0; i < request.installments().size(); i++) {
                var inst = request.installments().get(i);
                invoice.getInstallments().add(new InvoiceInstallment(
                        UUID.randomUUID(), invoice, i + 1, MoneyCalculator.scale2(inst.amount()), inst.dueDate()
                ));
            }
        }

        // Generar XML UBL 2.1, firmar (si hay certificado activo) y empaquetar ZIP
        byte[] unsignedXml = ublInvoiceBuilder.buildUnsignedInvoiceXml(invoice, activeCert != null);
        byte[] finalXml;
        boolean realWithCert = activeCert != null;
        if (activeCert != null) {
            byte[] pfxBytes = storageService.read(activeCert.getStorageKey());
            String certPass = encryptionService.decrypt(activeCert.getCertificatePasswordEncrypted());
            var validatedCert = certificateValidator.validateAndLoad(pfxBytes, certPass, company.getRuc());
            var signed = xmlSigner.sign(unsignedXml, validatedCert.privateKey(), validatedCert.certificate());
            finalXml = signed.signedXmlBytes();
            if (!xmlSigner.verify(finalXml, validatedCert.certificate().getPublicKey())) {
                throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "XML_SIGNATURE_VERIFICATION_FAILED",
                        "La firma digital XMLDSig generada no superó la verificación criptográfica");
            }
            invoice.setCertificateId(activeCert.getId());
            invoice.setXmlDigestValue(signed.digestValue());
            invoice.setXmlSignatureValue(signed.signatureValue());
        } else {
            finalXml = unsignedXml;
            invoice.setXmlDigestValue(xmlSigner.computeSimulatedDigest(unsignedXml));
        }

        // Validar XML generado contra XSD oficial OASIS UBL 2.1 y reglas tributarias SUNAT
        xmlSchemaValidator.validateInvoiceSunatRules(
                invoice, finalXml, sunatConfig.getIntegrationMode() == IntegrationMode.REAL && realWithCert);

        invoice.setQrPayload(qrCodeService.buildQrPayload(invoice));

        String baseFileName = invoice.getIssuerRuc() + "-" + invoice.getSunatDocTypeCode() + "-" + invoice.getFullDocumentNumber();
        String xmlFileName = baseFileName + ".xml";
        String zipFileName = baseFileName + ".zip";

        var storedXml = storageService.store(
                "documents/" + invoice.getEnvironment().name().toLowerCase(Locale.ROOT) + "/" + invoice.getId() + "/" + xmlFileName,
                finalXml);
        byte[] zipBytes = zipService.packSingleXml(xmlFileName, finalXml);
        var storedZip = storageService.store(
                "documents/" + invoice.getEnvironment().name().toLowerCase(Locale.ROOT) + "/" + invoice.getId() + "/" + zipFileName,
                zipBytes);

        invoice.setXmlStorageKey(storedXml.storageKey());
        invoice.setXmlSha256(storedXml.sha256());
        invoice.setZipStorageKey(storedZip.storageKey());
        invoice.setZipSha256(storedZip.sha256());

        boolean asyncDispatch = Boolean.TRUE.equals(request.asyncDispatch())
                || (invoice.getDocumentType() == InvoiceType.BOLETA && invoice.getDispatchMode() == BoletaDispatchMode.RESUMEN_DIARIO);
        if (!asyncDispatch) {
            invoice.transitionTo(InvoiceStatus.PROCESSING);
        }

        Invoice saved = invoiceRepository.saveAndFlush(invoice);

        if (asyncDispatch && invoice.getDispatchMode() == BoletaDispatchMode.INDIVIDUAL) {
            outboxRepository.save(new OutboxJob(
                    UUID.randomUUID(),
                    "EMIT_BILL",
                    "INVOICE",
                    saved.getId(),
                    null,
                    properties.worker() != null ? properties.worker().maxAttempts() : 6,
                    Instant.now()
            ));
        }

        InvoiceDtos.InvoiceResponse response = mapper.toResponse(saved);
        idempotencyService.record(idempotencyKey, OP_EMIT, "Invoice", saved.getId().toString(),
                reqHash, asyncDispatch ? 202 : 200, response);

        auditService.log("Invoice", saved.getId(), "PREPARE_EMISSION", user.userId().toString(),
                saved.getFullDocumentNumber() + " env=" + saved.getEnvironment() + " mode=" + saved.getIntegrationMode());

        return new PreparedEmission(
                false,
                response,
                saved.getId(),
                zipFileName,
                zipBytes,
                sunatConfigService.resolveEffectiveBillUrl(sunatConfig),
                sunatConfig.getSolUser(),
                solPassword,
                asyncDispatch
        );
    }

    @Transactional
    public InvoiceDtos.InvoiceResponse applyDispatchOutcome(UUID invoiceId, SunatDispatchResult result, String actorId) {
        Invoice invoice = invoiceRepository.findDetailedById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Comprobante no encontrado"));

        switch (result) {
            case SunatDispatchResult.Accepted accepted -> {
                storeCdr(invoice, accepted.cdrZipBytes());
                invoice.setSunatResponseCode(accepted.responseCode());
                invoice.setSunatDescription(accepted.description());
                invoice.setSunatNotes(mapper.serializeNotes(accepted.notes()));
                invoice.transitionTo(accepted.hasObservations()
                        ? InvoiceStatus.ACCEPTED_WITH_OBSERVATIONS
                        : InvoiceStatus.ACCEPTED);
                enqueueMs03NotificationIfEnabled(invoice);
            }
            case SunatDispatchResult.SimulatedAccepted sim -> {
                // En modo SIMULADO nunca fabricamos un CDR falso ni marcamos aceptación SUNAT real
                invoice.setSunatResponseCode("SIM-0");
                invoice.setSunatDescription(sim.detail());
                invoice.transitionTo(InvoiceStatus.ACCEPTED);
                enqueueMs03NotificationIfEnabled(invoice);
            }
            case SunatDispatchResult.Rejected rejected -> {
                if (rejected.cdrZipBytes() != null) {
                    storeCdr(invoice, rejected.cdrZipBytes());
                }
                invoice.setSunatResponseCode(rejected.errorCode());
                invoice.setSunatDescription(rejected.description());
                invoice.transitionTo(InvoiceStatus.REJECTED);
                enqueueMs03NotificationIfEnabled(invoice);
            }
            case SunatDispatchResult.TicketInProcess deferred -> {
                invoice.setSunatResponseCode(deferred.statusCode());
                invoice.setSunatDescription(deferred.detail());
                if (invoice.getStatus() != InvoiceStatus.PENDING) {
                    invoice.transitionTo(InvoiceStatus.SENT_PENDING_TICKET);
                }
            }
            case SunatDispatchResult.TicketReceived ticket -> {
                invoice.setSunatTicket(ticket.ticket());
                invoice.transitionTo(InvoiceStatus.SENT_PENDING_TICKET);
            }
            case SunatDispatchResult.PreTransmissionFailure failure -> {
                invoice.setSunatResponseCode(failure.errorCode());
                invoice.setSunatDescription(failure.detail());
                outboxRepository.save(new OutboxJob(UUID.randomUUID(), "EMIT_BILL", "INVOICE", invoice.getId(), null, 6, Instant.now().plusSeconds(60)));
            }
            case SunatDispatchResult.ProviderTransientFailure failure -> {
                invoice.setSunatResponseCode(failure.errorCode());
                invoice.setSunatDescription(failure.detail());
                outboxRepository.save(new OutboxJob(UUID.randomUUID(), "EMIT_BILL", "INVOICE", invoice.getId(), null, 6, Instant.now().plusSeconds(60)));
            }
            case SunatDispatchResult.ConfigurationFailure failure -> {
                invoice.setSunatResponseCode(failure.errorCode());
                invoice.setSunatDescription("Configuración requiere atención: " + failure.detail());
            }
            case SunatDispatchResult.UncertainTransport uncertain -> {
                invoice.setSunatResponseCode(uncertain.errorCode());
                invoice.setSunatDescription(uncertain.detail());
                invoice.transitionTo(InvoiceStatus.UNKNOWN);
                if (uncertain.transientRetryable()) {
                    outboxRepository.save(new OutboxJob(
                            UUID.randomUUID(),
                            "RECONCILE_OR_RETRY_BILL",
                            "INVOICE",
                            invoice.getId(),
                            null,
                            properties.worker() != null ? properties.worker().maxAttempts() : 6,
                            Instant.now().plusSeconds(15)
                    ));
                }
            }
        }

        Invoice saved = invoiceRepository.saveAndFlush(invoice);
        auditService.log("Invoice", saved.getId(), "DISPATCH_RESULT", actorId,
                "status=" + saved.getStatus() + " code=" + saved.getSunatResponseCode());
        return mapper.toResponse(saved);
    }

    /**
     * Marca el comprobante como UNKNOWN conservando número y código/detalle de error de red,
     * sin encolar un outbox duplicado cuando el propio OutboxWorker reprograma el job actual.
     */
    @Transactional
    public void recordUncertainWithoutEnqueue(UUID invoiceId, SunatDispatchResult.UncertainTransport uncertain, String actorId) {
        Invoice invoice = invoiceRepository.findDetailedById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Comprobante no encontrado"));
        if (invoice.getStatus().isTerminalAccepted()
                || invoice.getStatus() == InvoiceStatus.REJECTED
                || invoice.getStatus() == InvoiceStatus.VOIDED) {
            return;
        }
        invoice.setSunatResponseCode(uncertain.errorCode());
        invoice.setSunatDescription(uncertain.detail());
        invoice.transitionTo(InvoiceStatus.UNKNOWN);
        invoiceRepository.saveAndFlush(invoice);
        auditService.log("Invoice", invoice.getId(), "DISPATCH_UNCERTAIN", actorId,
                "status=" + invoice.getStatus() + " code=" + uncertain.errorCode());
    }

    private void storeCdr(Invoice invoice, byte[] cdrZipBytes) {
        if (cdrZipBytes == null) {
            return;
        }
        String cdrFileName = "R-" + invoice.getIssuerRuc() + "-" + invoice.getSunatDocTypeCode()
                + "-" + invoice.getFullDocumentNumber() + ".zip";
        var storedCdr = storageService.store(
                "documents/" + invoice.getEnvironment().name().toLowerCase(Locale.ROOT) + "/" + invoice.getId() + "/" + cdrFileName,
                cdrZipBytes);
        invoice.setCdrStorageKey(storedCdr.storageKey());
        invoice.setCdrSha256(storedCdr.sha256());
    }

    private void enqueueMs03NotificationIfEnabled(Invoice invoice) {
        { // Always retain the event, including when transport is temporarily disabled.
            outboxRepository.save(new OutboxJob(
                    UUID.randomUUID(),
                    "NOTIFY_MS03_STATUS",
                    "INVOICE",
                    invoice.getId(),
                    null,
                    properties.worker() != null ? properties.worker().maxAttempts() : 6,
                    Instant.now()
            ));
        }
    }

    private void validateScopeAndAmounts(InvoiceDtos.EmitInvoiceRequest request, SunatConfig sunatConfig) {
        String currency = request.currencyCode() != null && !request.currencyCode().isBlank()
                ? request.currencyCode().trim().toUpperCase(Locale.ROOT) : "PEN";
        if (!"PEN".equals(currency)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "UNSUPPORTED_CURRENCY",
                    "El alcance MVP solo admite moneda nacional PEN; recibido: " + currency);
        }
        String opType = request.operationTypeCode() != null && !request.operationTypeCode().isBlank()
                ? request.operationTypeCode().trim() : "0101";
        if (!"0101".equals(opType)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "UNSUPPORTED_OPERATION_TYPE",
                    "El alcance MVP solo admite tipo de operación '0101' (Venta Interna); recibido: " + opType);
        }
        if (sunatConfig.getIgvRate() == null || sunatConfig.getIgvRate().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_IGV_CONFIG",
                    "La tasa IGV configurada debe ser mayor a 0% para operaciones gravadas");
        }
    }

    private void validateCustomerAndPayment(InvoiceDtos.EmitInvoiceRequest request, BigDecimal totalAmount,
                                            LocalDate issueDate, PaymentCondition condition) {
        var cust = request.customer();
        String docNum = cust.documentNumber() != null ? cust.documentNumber().trim() : "";

        if (request.documentType() == InvoiceType.FACTURA) {
            if (cust.documentType() != CustomerDocType.RUC || !docNum.matches("^\\d{11}$")) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "RUC_REQUIRED_FOR_FACTURA",
                        "Para emitir FACTURA (01) el cliente debe tener RUC válido de 11 dígitos");
            }
            if (cust.name() == null || cust.name().isBlank()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CUSTOMER_NAME_REQUIRED",
                        "La razón social del cliente es obligatoria para FACTURA");
            }
            if (cust.address() == null || cust.address().isBlank()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ADDRESS_REQUIRED_FOR_FACTURA",
                        "La dirección fiscal del cliente es obligatoria para FACTURA");
            }
        } else {
            BigDecimal threshold = properties.sunat() != null && properties.sunat().boletaMinimumDniThreshold() != null
                    ? properties.sunat().boletaMinimumDniThreshold() : new BigDecimal("700.00");
            if (totalAmount.compareTo(threshold) > 0 && cust.documentType() == CustomerDocType.SIN_DOCUMENTO) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CUSTOMER_DOCUMENT_REQUIRED_OVER_700",
                        "Para BOLETA de venta superior a S/ " + threshold + " es obligatorio identificar al cliente (DNI/RUC/CE/PASAPORTE)");
            }
            switch (cust.documentType()) {
                case DNI -> {
                    if (!docNum.matches("^\\d{8}$")) {
                        throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DNI", "El DNI debe tener 8 dígitos numéricos");
                    }
                    requireCustomerName(cust.name());
                }
                case RUC -> {
                    if (!docNum.matches("^\\d{11}$")) {
                        throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RUC", "El RUC debe tener 11 dígitos numéricos");
                    }
                    requireCustomerName(cust.name());
                }
                case CE, PASAPORTE -> {
                    if (!docNum.matches("^[A-Za-z0-9]{6,12}$")) {
                        throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IDENTITY_DOCUMENT",
                                "El documento CE/Pasaporte debe tener entre 6 y 12 caracteres alfanuméricos");
                    }
                    requireCustomerName(cust.name());
                }
                case SIN_DOCUMENTO -> {
                    // Válido para boletas <= S/ 700.00
                }
            }
        }

        if (condition == PaymentCondition.CREDITO) {
            if (request.documentType() != InvoiceType.FACTURA) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CREDIT_ONLY_FOR_FACTURA",
                        "La forma de pago CRÉDITO con cuotas aplica únicamente a Facturas Electrónicas");
            }
            if (request.installments() == null || request.installments().isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INSTALLMENTS_REQUIRED_FOR_CREDIT",
                        "Debe registrar al menos una cuota para ventas al crédito");
            }
            BigDecimal pending = request.creditPendingAmount() != null
                    ? MoneyCalculator.scale2(request.creditPendingAmount()) : totalAmount;
            if (pending.compareTo(BigDecimal.ZERO) <= 0 || pending.compareTo(totalAmount) > 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CREDIT_PENDING_AMOUNT",
                        "El monto neto pendiente al crédito debe ser mayor a 0 y menor o igual al total");
            }
            BigDecimal sumInst = BigDecimal.ZERO;
            for (var inst : request.installments()) {
                if (!inst.dueDate().isAfter(issueDate)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INSTALLMENT_DUE_DATE",
                            "La fecha de vencimiento de cada cuota debe ser posterior a la fecha de emisión (" + issueDate + ")");
                }
                sumInst = sumInst.add(MoneyCalculator.scale2(inst.amount()));
            }
            if (sumInst.compareTo(pending) != 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INSTALLMENTS_SUM_MISMATCH",
                        "La suma de las cuotas (" + sumInst + ") debe coincidir exactamente con el monto neto pendiente (" + pending + ")");
            }
        }
    }

    private void requireCustomerName(String name) {
        if (name == null || name.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CUSTOMER_NAME_REQUIRED",
                    "El nombre o razón social del cliente es obligatorio");
        }
    }

    private String normalizeCustomerName(InvoiceDtos.EmitCustomerRequest cust) {
        if (cust.name() != null && !cust.name().isBlank()) {
            return cust.name().trim();
        }
        return "CLIENTE VARIOS";
    }

    private String normalizeCustomerDocNum(InvoiceDtos.EmitCustomerRequest cust) {
        if (cust.documentType() == CustomerDocType.SIN_DOCUMENTO) {
            return "-";
        }
        return cust.documentNumber() != null ? cust.documentNumber().trim().toUpperCase(Locale.ROOT) : "-";
    }

    private record ComputedLine(
            int lineNumber,
            UUID productId,
            UUID variantId,
            String sku,
            String description,
            String unitCode,
            BigDecimal quantity,
            String affectionCode,
            BigDecimal unitInclIgv,
            BigDecimal unitExclIgv,
            BigDecimal taxable,
            BigDecimal discount,
            BigDecimal igv,
            BigDecimal total
    ) {}
}
