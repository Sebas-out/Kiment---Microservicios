package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.company.CompanyDtos;
import com.kiments.billing.company.CompanyService;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.series.FiscalSeriesDtos;
import com.kiments.billing.series.FiscalSeriesService;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.client.SunatGatewayPort;
import com.kiments.billing.sunat.config.*;
import com.kiments.billing.sunat.xml.ZipPackageService;
import com.kiments.billing.support.TestJwtAndCertHelper;
import com.kiments.billing.worker.OutboxJob;
import com.kiments.billing.worker.OutboxJobRepository;
import com.kiments.billing.worker.OutboxWorker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class BillingWorkflowIntegrationTest {

    @TempDir
    Path tempDir;

    @Autowired CompanyService companyService;
    @Autowired SunatConfigService sunatConfigService;
    @Autowired FiscalSeriesService seriesService;
    @Autowired InvoiceEmissionService emissionService;
    @Autowired InvoiceReconciliationService reconciliationService;
    @Autowired InvoiceQueryService queryService;
    @Autowired VoidCommunicationService voidService;
    @Autowired DailySummaryService summaryService;
    @Autowired OutboxJobRepository outboxRepository;
    @Autowired OutboxWorker outboxWorker;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired InvoiceVoidWorkflow fiscalVoidWorkflow;
    @Autowired FiscalVoidDispatchService fiscalVoidDispatch;
    @Autowired DailySummaryRepository dailySummaryRepository;
    @Autowired DailySummaryTxService dailySummaryTx;
    @Autowired com.kiments.billing.crypto.StorageService storage;

    @Autowired ZipPackageService zipService;

    @MockitoBean
    SunatGatewayPort sunatGateway;

    private static final UUID BRANCH_A = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1");
    private static final UUID BRANCH_B = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2");

    private CurrentUser admin;
    private CurrentUser sellerA;
    private CurrentUser sellerB;

    @BeforeEach
    void setupSecurityAndCompany() throws Exception {
        admin = new CurrentUser(UUID.randomUUID(), "ADMIN", Set.of("INVOICE_CREATE", "INVOICE_READ"), null, null, "Admin", false);
        sellerA = new CurrentUser(UUID.randomUUID(), "VENTAS", Set.of("INVOICE_CREATE", "INVOICE_READ"), BRANCH_A, null, "Vendedor A", false);
        sellerB = new CurrentUser(UUID.randomUUID(), "VENTAS", Set.of("INVOICE_CREATE", "INVOICE_READ"), BRANCH_B, null, "Vendedor B", false);

        authenticate(admin);

        try {
            companyService.getPrimaryCompany();
        } catch (ApiException ex) {
            companyService.createPrimaryCompany(new CompanyDtos.CreateCompanyRequest(
                    "20601234567", "KIMENTS PERU S.A.C.", "KIMENTS", "KIMENTS",
                    "facturacion@kiments.pe", "999888777", "Av. Lima 100",
                    "15", "1501", "150101", "150101", "0000", true
            ), admin);
        }

        companyService.upsertBranchFiscalSetting(BRANCH_A,
                new CompanyDtos.UpsertBranchFiscalSettingRequest("0001", "Av. Tienda A 123", "150101", true), admin);
        companyService.upsertBranchFiscalSetting(BRANCH_B,
                new CompanyDtos.UpsertBranchFiscalSettingRequest("0002", "Av. Tienda B 456", "150115", true), admin);

        var pfx = TestJwtAndCertHelper.generateTestPfx(tempDir, "20601234567", "CertPass2026!");
        sunatConfigService.uploadCertificate(
                new MockMultipartFile("file", "cert-test.pfx", "application/x-pkcs12", pfx.pfxBytes()),
                pfx.password(), admin);

        sunatConfigService.upsertConfig(new SunatConfigDtos.UpdateSunatConfigRequest(
                SunatEnvironment.BETA, IntegrationMode.REAL, true,
                "MODDATOS", "MODDATOS", false, new BigDecimal("18.00"),
                BoletaDispatchMode.INDIVIDUAL, null, null, null, null, false, null, null, null
        ), admin);

        var existingSeries = seriesService.list(SunatEnvironment.BETA);
        if (existingSeries.stream().noneMatch(s -> s.seriesCode().equals("F001"))) {
            seriesService.create(new FiscalSeriesDtos.CreateFiscalSeriesRequest(
                    "FACTURA", SunatEnvironment.BETA, "F001", 0L, true, true), admin);
        }
        if (existingSeries.stream().noneMatch(s -> s.seriesCode().equals("B001"))) {
            seriesService.create(new FiscalSeriesDtos.CreateFiscalSeriesRequest(
                    "BOLETA", SunatEnvironment.BETA, "B001", 0L, true, true), admin);
        }
        reset(sunatGateway);
    }

    @Test
    void enforcesIdempotencyConflictDuplicateSaleAndBranchIsolation() {
        authenticate(sellerA);
        UUID saleId = UUID.randomUUID();
        var req = sampleFacturaRequest(saleId, BRANCH_A, new BigDecimal("118.00"));

        byte[] cdrZip = buildCdrZip("0", "La Factura ha sido aceptada", null);
        when(sunatGateway.sendBill(any())).thenReturn(
                new SunatDispatchResult.Accepted("0", "Aceptada", List.of(), cdrZip, new byte[]{1}));

        var res1 = emissionService.emit(req, "idem-key-1", sellerA);
        assertEquals(InvoiceStatus.ACCEPTED, res1.response().status());
        assertEquals("F001", res1.response().seriesCode());
        assertFalse(res1.response().simulated());

        // Misma key + mismo payload -> replay idempotente sin llamar de nuevo a SUNAT
        var replay = emissionService.emit(req, "idem-key-1", sellerA);
        assertEquals(res1.response().id(), replay.response().id());
        verify(sunatGateway, times(1)).sendBill(any());

        // Misma key + distinto payload -> 409 CONFLICT
        var alteredReq = sampleFacturaRequest(UUID.randomUUID(), BRANCH_A, new BigDecimal("118.00"));
        ApiException conflictEx = assertThrows(ApiException.class,
                () -> emissionService.emit(alteredReq, "idem-key-1", sellerA));
        assertEquals(HttpStatus.CONFLICT, conflictEx.getStatus());

        // Mismo saleId con key distinta -> 409 SALE_ALREADY_HAS_ACTIVE_INVOICE
        ApiException dupSaleEx = assertThrows(ApiException.class,
                () -> emissionService.emit(req, "idem-key-other", sellerA));
        assertEquals("SALE_ALREADY_HAS_ACTIVE_INVOICE", dupSaleEx.getErrorCode());

        // Vendedor de otra sucursal B -> 403 BRANCH_ACCESS_DENIED (anti-IDOR)
        authenticate(sellerB);
        ApiException idorEx = assertThrows(ApiException.class,
                () -> queryService.getById(res1.response().id()));
        assertEquals(HttpStatus.FORBIDDEN, idorEx.getStatus());

        // Vendedor A tampoco puede emitir en sucursal B
        authenticate(sellerA);
        var wrongBranchReq = sampleFacturaRequest(UUID.randomUUID(), BRANCH_B, new BigDecimal("118.00"));
        ApiException wrongBranchEx = assertThrows(ApiException.class,
                () -> emissionService.emit(wrongBranchReq, "idem-wrong-branch", sellerA));
        assertEquals(HttpStatus.FORBIDDEN, wrongBranchEx.getStatus());
    }

    @Test
    void recoversFromTransportTimeoutWithoutReassigningCorrelative() {
        authenticate(sellerA);
        UUID saleId = UUID.randomUUID();
        var req = sampleFacturaRequest(saleId, BRANCH_A, new BigDecimal("118.00"));

        when(sunatGateway.sendBill(any()))
                .thenReturn(new SunatDispatchResult.UncertainTransport("TIMEOUT", "Socket timeout", true))
                .thenReturn(new SunatDispatchResult.Accepted("0", "Aceptada tras reintento",
                        List.of("4014 - Observación de prueba"), buildCdrZip("0", "Aceptada", "4014 - Observación de prueba"), new byte[]{1}));

        var res1 = emissionService.emit(req, "idem-timeout-1", sellerA);
        assertEquals(InvoiceStatus.UNKNOWN, res1.response().status());
        long originalCorrelative = res1.response().correlativeNumber();
        String originalDocNumber = res1.response().fullDocumentNumber();

        // Debe existir un OutboxJob pendiente de reconciliación/reintento
        List<OutboxJob> jobs = outboxRepository.findByAggregateIdOrderByCreatedAtDesc(res1.response().id());
        assertFalse(jobs.isEmpty());
        OutboxJob job = jobs.get(0);
        job.setNextRunAt(Instant.now().minusSeconds(1));
        outboxRepository.saveAndFlush(job);

        List<UUID> claimed = outboxWorker.claimBatch(100);
        assertTrue(claimed.contains(job.getId()));
        outboxWorker.processSingleJob(job.getId());

        var afterRecovery = queryService.getById(res1.response().id());
        assertEquals(InvoiceStatus.UNKNOWN, afterRecovery.status());
        verify(sunatGateway, times(1)).sendBill(any());
        assertEquals(originalCorrelative, afterRecovery.correlativeNumber());
        assertEquals(originalDocNumber, afterRecovery.fullDocumentNumber());
        assertTrue(afterRecovery.sunatNotes().isEmpty());
    }

    @Test
    void allocatesCorrelativesConcurrentlyWithoutDuplicates() throws Exception {
        authenticate(admin);
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        when(sunatGateway.sendBill(any())).thenAnswer(inv -> new SunatDispatchResult.Accepted(
                "0", "OK", List.of(), buildCdrZip("0", "OK", null), new byte[]{1}));

        CountDownLatch latch = new CountDownLatch(1);
        List<Future<InvoiceDtos.InvoiceResponse>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                authenticate(admin);
                latch.await();
                var req = sampleFacturaRequest(UUID.randomUUID(), BRANCH_A, new BigDecimal("118.00"));
                return emissionService.emit(req, "concurrent-" + UUID.randomUUID(), admin).response();
            }));
        }
        latch.countDown();
        Set<Long> numbers = new java.util.HashSet<>();
        for (var f : futures) {
            numbers.add(f.get(15, TimeUnit.SECONDS).correlativeNumber());
        }
        pool.shutdown();
        assertEquals(threads, numbers.size());
    }

    @Test
    void supportsSimulatedModeWithoutFakeCdrAndPreservesBetaInvoices() {
        authenticate(admin);
        sunatConfigService.upsertConfig(new SunatConfigDtos.UpdateSunatConfigRequest(
                SunatEnvironment.BETA, IntegrationMode.SIMULADO, true,
                "MODDATOS", null, false, new BigDecimal("18.00"),
                BoletaDispatchMode.INDIVIDUAL, null, null, null, null, false, null, null, null
        ), admin);

        var simRes = emissionService.emit(
                sampleBoletaRequest(UUID.randomUUID(), BRANCH_A, new BigDecimal("50.00"), CustomerDocType.SIN_DOCUMENTO, null),
                "idem-sim-1", admin);
        assertTrue(simRes.response().simulated());
        assertFalse(simRes.response().hasCdr());
        assertEquals("SIM-0", simRes.response().sunatResponseCode());
        assertEquals(SunatEnvironment.BETA, simRes.response().environment());

        // Omitir solPassword en PUT conserva la clave anterior
        var cfg = sunatConfigService.getConfig();
        assertTrue(cfg.hasSolPassword());

        // Intentar activar PRODUCCION sin SUNAT_PRODUCTION_DEPLOYMENT_ALLOWED=true debe fallar
        ApiException prodDenied = assertThrows(ApiException.class, () -> sunatConfigService.upsertConfig(
                new SunatConfigDtos.UpdateSunatConfigRequest(
                        SunatEnvironment.PRODUCCION, IntegrationMode.REAL, true,
                        null, null, false, null, null, null, null, null, null, false, null, null, null),
                admin));
        assertEquals("PRODUCTION_DEPLOYMENT_DISABLED", prodDenied.getErrorCode());

        // Boleta > 700 sin documento debe rechazarse
        ApiException over700 = assertThrows(ApiException.class, () -> emissionService.emit(
                sampleBoletaRequest(UUID.randomUUID(), BRANCH_A, new BigDecimal("701.00"), CustomerDocType.SIN_DOCUMENTO, null),
                "idem-over700", admin));
        assertEquals("CUSTOMER_DOCUMENT_REQUIRED_OVER_700", over700.getErrorCode());
    }

    @Test
    void processesDailySummaryAndVoidWorkflow() {
        authenticate(admin);
        sunatConfigService.upsertConfig(new SunatConfigDtos.UpdateSunatConfigRequest(
                SunatEnvironment.BETA, IntegrationMode.REAL, true,
                "MODDATOS", "MODDATOS", false, new BigDecimal("18.00"),
                BoletaDispatchMode.RESUMEN_DIARIO, null, null, null, null, false, null, null, null
        ), admin);

        var bRes = emissionService.emit(
                sampleBoletaRequest(UUID.randomUUID(), BRANCH_A, new BigDecimal("59.00"), CustomerDocType.DNI, "12345678"),
                "idem-boleta-rc-1", admin);
        assertTrue(bRes.acceptedAsync());
        assertEquals(InvoiceStatus.PENDING, bRes.response().status());

        when(sunatGateway.sendSummary(any())).thenReturn(new SunatDispatchResult.TicketReceived("9988776655"));
        when(sunatGateway.getStatus(eq("9988776655"), any(), any(), any(), any())).thenReturn(
                new SunatDispatchResult.Accepted("0", "Resumen aceptado", List.of(), buildCdrZip("0", "Resumen OK", null), new byte[]{1}));

        var summary = summaryService.sendDailySummary(LocalDate.now(InvoicePersistenceTxService.LIMA_ZONE), admin);
        assertEquals(SummaryStatus.TICKET_RECEIVED, summary.status());
        assertEquals("9988776655", summary.sunatTicket());

        var polled = summaryService.pollTicketStatus(summary.id(), admin);
        assertEquals(SummaryStatus.ACCEPTED, polled.status());
        assertEquals(InvoiceStatus.ACCEPTED, queryService.getById(bRes.response().id()).status());
    }

    @Test
    void registerFiltersSaleIdsAndFiscalStatusBeforePagingAndEnforcesBranch() {
        authenticate(admin);
        sunatConfigService.upsertConfig(new SunatConfigDtos.UpdateSunatConfigRequest(
                SunatEnvironment.BETA, IntegrationMode.SIMULADO, true,
                "MODDATOS", null, false, new BigDecimal("18.00"),
                BoletaDispatchMode.INDIVIDUAL, null, null, null, null, false, null, null, null), admin);
        UUID selectedSale=UUID.randomUUID();
        var selected=emissionService.emit(sampleFacturaRequest(selectedSale,BRANCH_A,new BigDecimal("118.00")),"register-"+UUID.randomUUID(),admin).response();
        emissionService.emit(sampleFacturaRequest(UUID.randomUUID(),BRANCH_B,new BigDecimal("118.00")),"register-"+UUID.randomUUID(),admin);
        var filter=new InvoiceRegisterService.Filter(null,InvoiceType.FACTURA,"ACCEPTED",SunatEnvironment.BETA,null,null,null,null,null);
        var page=queryService.register(filter,Set.of(selectedSale),0,1);
        assertEquals(1,page.totalElements());assertEquals(selected.id(),page.content().getFirst().id());
        assertEquals(0,queryService.register(filter,Set.of(),0,1).totalElements());
        authenticate(sellerB);
        assertEquals(0,queryService.register(filter,Set.of(selectedSale),0,1).totalElements());
        var forbidden=new InvoiceRegisterService.Filter(BRANCH_A,null,null,null,null,null,null,null,null);
        assertThrows(ApiException.class,()->queryService.register(forbidden,null,0,1));
    }

    @Test
    void boletaVoidUsesConditionThreeIsIdempotentAndWaitsForCdr() throws Exception {
        authenticate(admin);
        when(sunatGateway.sendBill(any())).thenReturn(new SunatDispatchResult.Accepted("0","Aceptado",List.of(),buildCdrZip("0","OK",null),new byte[]{1}));
        var emitted=emissionService.emit(sampleBoletaRequest(UUID.randomUUID(),BRANCH_A,new BigDecimal("59.00"),CustomerDocType.DNI,"12345678"),"boleta-void-"+UUID.randomUUID(),admin).response();
        String originalCdr=emitted.cdrSha256();
        assertThrows(ApiException.class,()->fiscalVoidWorkflow.request(emitted.id(),"Error de emisión",false,admin));
        var prepared=fiscalVoidWorkflow.request(emitted.id(),"Error de emisión",true,admin);
        assertEquals(InvoiceStatus.VOID_PENDING,prepared.status());
        UUID operation=prepared.summaryId();
        var repeat=fiscalVoidWorkflow.request(emitted.id(),"Error de emisión",true,admin);
        assertEquals(operation,repeat.summaryId());
        assertEquals(1,outboxRepository.findAll().stream().filter(job->job.getAggregateId().equals(operation)&&job.getJobType().equals("SEND_FISCAL_SUMMARY")).count());
        var summary=dailySummaryRepository.findDetailedById(operation).orElseThrow();
        assertEquals("3",summary.getItems().getFirst().getStatusCode());
        assertTrue(new String(storage.read(summary.getXmlStorageKey()),StandardCharsets.UTF_8).contains("<cbc:ConditionCode>3</cbc:ConditionCode>"));
        when(sunatGateway.sendSummary(any())).thenAnswer(call->{assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());return new SunatDispatchResult.TicketReceived("void-test-ticket");});
        assertTrue(fiscalVoidDispatch.dispatch(operation,true));
        assertEquals(InvoiceStatus.VOID_PENDING,queryService.getById(emitted.id()).status());
        byte[] expectedVoidCdr=buildCdrZip("0","Baja OK",null);
        dailySummaryTx.applySummaryOutcome(operation,new SunatDispatchResult.Accepted("0","Baja aceptada",List.of(),expectedVoidCdr,new byte[]{1}),"test");
        assertEquals(InvoiceStatus.VOIDED,queryService.getById(emitted.id()).status());
        assertEquals(originalCdr,queryService.getById(emitted.id()).cdrSha256());
        assertEquals("ACCEPTED",fiscalVoidWorkflow.status(emitted.id()).operationStatus());
        assertEquals("0",fiscalVoidWorkflow.status(emitted.id()).responseCode());
        assertTrue(fiscalVoidWorkflow.status(emitted.id()).operationCode().startsWith("RC-"));
        assertTrue(fiscalVoidWorkflow.status(emitted.id()).hasCdr());
        var voidCdr=fiscalVoidWorkflow.cdr(emitted.id());assertTrue(voidCdr.fileName().contains("-RC-"));
        assertArrayEquals(expectedVoidCdr,voidCdr.bytes());
        assertFalse(java.util.Arrays.equals(queryService.getCdr(emitted.id()).bytes(),voidCdr.bytes()));
        authenticate(sellerB);assertThrows(ApiException.class,()->fiscalVoidWorkflow.cdr(emitted.id()));authenticate(admin);
        fiscalVoidDispatch.dispatch(operation,true);verify(sunatGateway,times(1)).sendSummary(any());
    }

    @Test
    void rejectedBoletaVoidRestoresAcceptanceAndDoesNotChangeEmissionCdr() throws Exception {
        authenticate(admin);
        when(sunatGateway.sendBill(any())).thenReturn(new SunatDispatchResult.Accepted("0","Aceptado",List.of(),buildCdrZip("0","OK",null),new byte[]{1}));
        var emitted=emissionService.emit(sampleBoletaRequest(UUID.randomUUID(),BRANCH_A,new BigDecimal("59.00"),CustomerDocType.DNI,"12345678"),"boleta-reject-"+UUID.randomUUID(),admin).response();
        var pending=fiscalVoidWorkflow.request(emitted.id(),"Error de prueba",true,admin);
        dailySummaryTx.applySummaryOutcome(pending.summaryId(),new SunatDispatchResult.Rejected("2000","Baja rechazada",null,null),"test");
        assertEquals(InvoiceStatus.ACCEPTED,queryService.getById(emitted.id()).status());
        assertEquals(emitted.cdrSha256(),queryService.getById(emitted.id()).cdrSha256());
        assertEquals("REJECTED",fiscalVoidWorkflow.status(emitted.id()).operationStatus());
        assertFalse(fiscalVoidWorkflow.status(emitted.id()).hasCdr());
        assertThrows(ApiException.class,()->fiscalVoidWorkflow.cdr(emitted.id()));
    }

    @Test
    void uncertainVoidSendIsNeverBlindlyRepeatedAndCrossBranchIsDenied() throws Exception {
        authenticate(admin);
        when(sunatGateway.sendBill(any())).thenReturn(new SunatDispatchResult.Accepted("0","Aceptado",List.of(),buildCdrZip("0","OK",null),new byte[]{1}));
        var emitted=emissionService.emit(sampleFacturaRequest(UUID.randomUUID(),BRANCH_A,new BigDecimal("118.00")),"factura-void-"+UUID.randomUUID(),admin).response();
        authenticate(sellerB);assertThrows(ApiException.class,()->fiscalVoidWorkflow.request(emitted.id(),"Prueba",true,sellerB));
        authenticate(admin);var prepared=fiscalVoidWorkflow.request(emitted.id(),"Prueba",true,admin);
        when(sunatGateway.sendSummary(any())).thenReturn(new SunatDispatchResult.UncertainTransport("READ_TIMEOUT","Ticket no recibido",true));
        assertThrows(FiscalVoidDispatchService.AttentionRequired.class,()->fiscalVoidDispatch.dispatch(prepared.voidId(),false));
        assertThrows(FiscalVoidDispatchService.AttentionRequired.class,()->fiscalVoidDispatch.dispatch(prepared.voidId(),false));
        verify(sunatGateway,times(1)).sendSummary(any());
        assertEquals(InvoiceStatus.VOID_PENDING,queryService.getById(emitted.id()).status());
        assertEquals("UNKNOWN",fiscalVoidWorkflow.status(emitted.id()).operationStatus());
    }

    private void authenticate(CurrentUser user) {
        var authorities = new java.util.ArrayList<SimpleGrantedAuthority>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + user.role()));
        user.permissions().forEach(p -> authorities.add(new SimpleGrantedAuthority(p)));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, authorities));
    }

    private InvoiceDtos.EmitInvoiceRequest sampleFacturaRequest(UUID saleId, UUID branchId, BigDecimal total) {
        return new InvoiceDtos.EmitInvoiceRequest(
                saleId, branchId, InvoiceType.FACTURA, null, null, "PEN", "0101", true,
                PaymentCondition.CONTADO, null, null,
                new InvoiceDtos.EmitCustomerRequest(CustomerDocType.RUC, "20100066603", "CLIENTE TEST S.A.C.", "Av. Test 123", null),
                List.of(new InvoiceDtos.EmitItemRequest(
                        UUID.randomUUID(), UUID.randomUUID(), "SKU-001", "Polo Clásico", "NIU",
                        BigDecimal.ONE, total, BigDecimal.ZERO, total, "10"
                )),
                total, false
        );
    }

    private InvoiceDtos.EmitInvoiceRequest sampleBoletaRequest(UUID saleId, UUID branchId, BigDecimal total,
                                                               CustomerDocType docType, String docNum) {
        return new InvoiceDtos.EmitInvoiceRequest(
                saleId, branchId, InvoiceType.BOLETA, null, null, "PEN", "0101", true,
                PaymentCondition.CONTADO, null, null,
                new InvoiceDtos.EmitCustomerRequest(docType, docNum, docType == CustomerDocType.SIN_DOCUMENTO ? null : "JUAN PEREZ", null, null),
                List.of(new InvoiceDtos.EmitItemRequest(
                        UUID.randomUUID(), UUID.randomUUID(), "SKU-002", "Gorra", "NIU",
                        BigDecimal.ONE, total, BigDecimal.ZERO, total, "10"
                )),
                total, false
        );
    }

    private byte[] buildCdrZip(String code, String desc, String note) {
        String noteTag = note != null ? "<cbc:Note>" + note + "</cbc:Note>" : "";
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ApplicationResponse xmlns="urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2"
                                     xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
                                     xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
                    <cac:DocumentResponse>
                        <cac:Response>
                            <cbc:ResponseCode>%s</cbc:ResponseCode>
                            <cbc:Description>%s</cbc:Description>
                        </cac:Response>
                    </cac:DocumentResponse>
                    %s
                </ApplicationResponse>
                """.formatted(code, desc, noteTag);
        return zipService.packSingleXml("R-test.xml", xml.getBytes(StandardCharsets.UTF_8));
    }
}
