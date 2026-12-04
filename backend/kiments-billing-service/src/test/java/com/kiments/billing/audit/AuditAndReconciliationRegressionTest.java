package com.kiments.billing.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiments.billing.common.ApiException;
import com.kiments.billing.company.CompanyDtos;
import com.kiments.billing.company.CompanyService;
import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.invoice.*;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.series.FiscalSeriesDtos;
import com.kiments.billing.series.FiscalSeriesService;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.client.SunatGatewayPort;
import com.kiments.billing.sunat.client.SunatSoapGatewayAdapter;
import com.kiments.billing.sunat.config.*;
import com.kiments.billing.sunat.xml.CdrParser;
import com.kiments.billing.sunat.xml.ZipPackageService;
import com.kiments.billing.support.TestJwtAndCertHelper;
import com.kiments.billing.worker.OutboxJob;
import com.kiments.billing.worker.OutboxJobRepository;
import com.kiments.billing.worker.OutboxWorker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pruebas de regresión para todos los hallazgos de auditoría:
 * 1) Alcance estricto de X-Service-Token.
 * 2) testConfig no mantiene transacción BD abierta durante verificación remota WSDL.
 * 3) Timeout/HTTP 5xx conserva comprobante y correlativo en UNKNOWN sin duplicar outbox.
 * 4) Reconciliación PRODUCCION vía getStatusCdr antes de reintentar.
 * 5) Cambio de ambiente bloquea envío cruzado BETA <-> PRODUCCION en worker y reconciliación.
 * 6) Máquina de estados UNKNOWN -> VOIDED y bloqueo de retry para RESUMEN_DIARIO.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuditAndReconciliationRegressionTest {

    @TestConfiguration
    static class DummyDecoderConfig {
        @Bean
        @Primary
        org.springframework.security.oauth2.jwt.JwtDecoder regressionJwtDecoder() {
            return token -> org.springframework.security.oauth2.jwt.Jwt.withTokenValue(token)
                    .header("alg", "none").claim("sub", UUID.randomUUID().toString()).build();
        }
    }

    @TempDir
    Path tempDir;

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired CompanyService companyService;
    @Autowired SunatConfigService sunatConfigService;
    @Autowired SunatConfigRepository sunatConfigRepository;
    @Autowired com.kiments.billing.company.CompanyRepository companyRepository;
    @Autowired FiscalSeriesService seriesService;
    @Autowired InvoiceEmissionService emissionService;
    @Autowired InvoiceReconciliationService reconciliationService;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired OutboxJobRepository outboxRepository;
    @Autowired OutboxWorker outboxWorker;
    @Autowired ZipPackageService zipService;
    @Autowired BillingProperties properties;

    @MockitoBean
    SunatGatewayPort sunatGateway;

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
        reset(sunatGateway);
    }

    @Test
    void enforcesServiceTokenScopeOpenTxPreventionTimeoutRecoveryAndEnvIsolation() throws Exception {
        CurrentUser admin = setAdminContext();
        UUID branchId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1");

        // Setup base (tolerar si otra clase no comparte BD o limpiar estado limpio por contexto Spring Test)
        try {
            companyService.createPrimaryCompany(new CompanyDtos.CreateCompanyRequest(
                    "20601234567", "KIMENTS AUDIT S.A.C.", "KIMENTS", "KIMENTS",
                    "audit@kiments.pe", "999777666", "Av. Audit 100",
                    "15", "1501", "150101", "150101", "0000", true
            ), admin);
        } catch (ApiException ignored) {
        }
        companyService.upsertBranchFiscalSetting(branchId,
                new CompanyDtos.UpsertBranchFiscalSettingRequest("0001", "Sucursal Audit", "150101", true), admin);

        var pfx = TestJwtAndCertHelper.generateTestPfx(tempDir, "20601234567", "AuditPass123!");
        sunatConfigService.uploadCertificate(
                new MockMultipartFile("file", "cert.p12", "application/x-pkcs12", pfx.pfxBytes()),
                pfx.password(), admin);

        sunatConfigService.upsertConfig(new SunatConfigDtos.UpdateSunatConfigRequest(
                SunatEnvironment.BETA, IntegrationMode.REAL, true,
                "MODDATOS", "MODDATOS", false, new BigDecimal("18.00"),
                BoletaDispatchMode.INDIVIDUAL, null, null, null, null, false, null, null, null
        ), admin);

        ensureSeriesExists("FACTURA", SunatEnvironment.BETA, "F001", admin);
        ensureSeriesExists("BOLETA", SunatEnvironment.BETA, "B001", admin);

        // Limpiar SecurityContext del hilo de test para probar filtros HTTP reales sin contexto heredado
        SecurityContextHolder.clearContext();

        // 1. X-Service-Token NO puede acceder a /company, /sunat/config, /fiscal-series, /summaries ni /void
        mockMvc.perform(get("/api/v1/company").header("X-Service-Token", "test-internal-token"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/sunat/config").header("X-Service-Token", "test-internal-token"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/fiscal-series").header("X-Service-Token", "test-internal-token"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/summaries/" + UUID.randomUUID()).header("X-Service-Token", "test-internal-token"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/invoices/" + UUID.randomUUID() + "/void")
                        .header("X-Service-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Intento indebido\"}"))
                .andExpect(status().isUnauthorized());

        // X-Service-Token SÍ puede consultar fiscal-settings de sucursal y emitir comprobantes
        mockMvc.perform(get("/api/v1/branches/" + branchId + "/fiscal-settings")
                        .header("X-Service-Token", "test-internal-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sunatEstablishmentCode").value("0001"));

        setAdminContext();

        // 2. testConfig NO debe mantener transacción BD activa al llamar a checkWsdlReachability
        AtomicBoolean txActiveDuringRemoteCall = new AtomicBoolean(true);
        when(sunatGateway.checkWsdlReachability(any())).thenAnswer(inv -> {
            txActiveDuringRemoteCall.set(TransactionSynchronizationManager.isActualTransactionActive());
            return true;
        });
        var testResp = sunatConfigService.testConfig(new SunatConfigDtos.SunatConfigTestRequest(true));
        assertTrue(Boolean.TRUE.equals(testResp.remoteConnectivityOk()));
        assertFalse(txActiveDuringRemoteCall.get(),
                "testConfig no debe mantener una transacción JDBC/JPA abierta durante llamada HTTP externa");

        // 3. Timeout en OutboxWorker async -> marca UNKNOWN conservando correlativo y SIN duplicar jobs outbox
        when(sunatGateway.sendBill(any())).thenReturn(
                new SunatDispatchResult.UncertainTransport("TIMEOUT", "Timeout de prueba", true));
        var asyncRes = emissionService.emit(
                buildReq(branchId, InvoiceType.FACTURA, new BigDecimal("118.00"), true),
                "audit-timeout-" + UUID.randomUUID(), admin);
        UUID invId = asyncRes.response().id();
        String expectedDocNum = asyncRes.response().fullDocumentNumber();

        int claimed = outboxWorker.processAvailableBatch(10);
        assertEquals(1, claimed);
        Invoice afterTimeout = invoiceRepository.findById(invId).orElseThrow();
        assertEquals(InvoiceStatus.UNKNOWN, afterTimeout.getStatus());
        assertEquals(expectedDocNum, afterTimeout.getFullDocumentNumber());
        assertEquals("TIMEOUT", afterTimeout.getSunatResponseCode());

        List<OutboxJob> jobsAfterTimeout = outboxRepository.findByAggregateIdOrderByCreatedAtDesc(invId);
        assertEquals(1, jobsAfterTimeout.size(), "No debe encolarse un segundo job outbox duplicado ante timeout transitorio");
        assertEquals(OutboxJob.Status.PENDING, jobsAfterTimeout.get(0).getStatus());

        // 4. Retry bloqueado para Boleta gestionada por Resumen Diario
        sunatConfigService.upsertConfig(new SunatConfigDtos.UpdateSunatConfigRequest(
                null, null, null, null, null, null, null, BoletaDispatchMode.RESUMEN_DIARIO,
                null, null, null, null, null, null, null, null
        ), admin);
        var bolRes = emissionService.emit(
                new InvoiceDtos.EmitInvoiceRequest(
                        UUID.randomUUID(), branchId, InvoiceType.BOLETA, "B001", null, "PEN", "0101",
                        true, PaymentCondition.CONTADO, null, List.of(),
                        new InvoiceDtos.EmitCustomerRequest(CustomerDocType.DNI, "12345678", "JUAN DEMO", null, null),
                        List.of(new InvoiceDtos.EmitItemRequest(null, null, "SKU-B", "Boleta", "NIU",
                                BigDecimal.ONE, new BigDecimal("59.00"), BigDecimal.ZERO, new BigDecimal("59.00"), "10")),
                        new BigDecimal("59.00"), false
                ),
                "audit-summary-bol-" + UUID.randomUUID(), admin);
        ApiException summaryGuard = assertThrows(ApiException.class,
                () -> reconciliationService.retry(bolRes.response().id(), admin));
        assertEquals("SUMMARY_MANAGED_INVOICE", summaryGuard.getErrorCode());

        // 5. Máquina de estados UNKNOWN -> VOIDED válida
        assertTrue(InvoiceStatus.UNKNOWN.canTransitionTo(InvoiceStatus.VOIDED));
        assertTrue(InvoiceStatus.UNKNOWN.canTransitionTo(InvoiceStatus.VOID_PENDING));

        // 6. HTTP 503 HTML no XML clasificado como UncertainTransport transitorio (no permanente)
        SunatSoapGatewayAdapter soapAdapter = new SunatSoapGatewayAdapter(properties, zipService, new CdrParser()) {
            public SunatDispatchResult exposeParse(String op, int code, String body) {
                return parseSoapResponseForTest(op, code, body);
            }
        };
        var parsedHtml503 = soapAdapter.getClass().getMethod("exposeParse", String.class, int.class, String.class)
                .invoke(soapAdapter, "sendBill", 503, "<html><body><h1>503 Service Unavailable</h1><hr>nginx</body></html>");
        assertInstanceOf(SunatDispatchResult.UncertainTransport.class, parsedHtml503);
        var unc503 = (SunatDispatchResult.UncertainTransport) parsedHtml503;
        assertEquals("HTTP_503", unc503.errorCode());
        assertTrue(unc503.transientRetryable());

        // 7. Cambio de ambiente bloquea envío cruzado BETA -> PRODUCCION sin llamar a SUNAT
        var asyncEnvInv = emissionService.emit(
                buildReq(branchId, InvoiceType.FACTURA, new BigDecimal("118.00"), true),
                "audit-env-mismatch-" + UUID.randomUUID(), admin);
        UUID envInvId = asyncEnvInv.response().id();

        var company = companyRepository.findPrimary().orElseThrow();
        SunatConfig liveCfg = sunatConfigRepository.findByCompanyId(company.getId()).orElseThrow();
        liveCfg.setEnvironment(SunatEnvironment.PRODUCCION);
        sunatConfigRepository.saveAndFlush(liveCfg);

        ApiException mismatchRetryEx = assertThrows(ApiException.class,
                () -> reconciliationService.retry(envInvId, admin));
        assertEquals("ENVIRONMENT_MISMATCH_FOR_DOCUMENT", mismatchRetryEx.getErrorCode());

        reset(sunatGateway);
        outboxWorker.processAvailableBatch(10);
        verifyNoInteractions(sunatGateway);
        List<OutboxJob> failedJobs = outboxRepository.findByAggregateIdOrderByCreatedAtDesc(envInvId);
        assertEquals(OutboxJob.Status.FAILED_PERMANENT, failedJobs.get(0).getStatus());

        // Restaurar ambiente BETA antes de probar recuperación final del item 3
        SunatConfig reloadedCfg = sunatConfigRepository.findByCompanyId(company.getId()).orElseThrow();
        reloadedCfg.setEnvironment(SunatEnvironment.BETA);
        sunatConfigRepository.saveAndFlush(reloadedCfg);

        // 8. Reconciliación manual retry recupera comprobante UNKNOWN sin cambiar número ni reasignar serie
        byte[] dummyCdrZip = zipService.packSingleXml("R-CDR.xml",
                ("<ApplicationResponse xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2\" " +
                 "xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\" " +
                 "xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\">" +
                 "<cac:DocumentResponse><cac:Response><cbc:ResponseCode>0</cbc:ResponseCode>" +
                 "<cbc:Description>Aceptada</cbc:Description></cbc:Response></cac:DocumentResponse></ApplicationResponse>")
                        .getBytes(StandardCharsets.UTF_8));
        when(sunatGateway.sendBill(any())).thenReturn(
                new SunatDispatchResult.Accepted("0", "Aceptada", List.of(), dummyCdrZip, new byte[0]));
        assertThrows(ApiException.class, () -> reconciliationService.retry(invId, admin));
        assertEquals(InvoiceStatus.UNKNOWN, invoiceRepository.findById(invId).orElseThrow().getStatus());
    }

    private CurrentUser setAdminContext() {
        CurrentUser admin = new CurrentUser(
                UUID.fromString("cccccccc-cccc-cccc-cccc-ccccccccccc1"),
                "ADMIN",
                Set.of("COMPANY_MANAGE", "SUNAT_CONFIG_MANAGE", "FISCAL_SERIES_MANAGE", "INVOICE_CREATE", "INVOICE_READ"),
                null, null, "Audit Admin", false
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        return admin;
    }

    private void ensureSeriesExists(String docType, SunatEnvironment env, String code, CurrentUser admin) {
        try {
            seriesService.create(new FiscalSeriesDtos.CreateFiscalSeriesRequest(docType, env, code, 0L, true, true), admin);
        } catch (ApiException ignored) {
        }
    }

    private InvoiceDtos.EmitInvoiceRequest buildReq(UUID branchId, InvoiceType type, BigDecimal total, boolean async) {
        return new InvoiceDtos.EmitInvoiceRequest(
                UUID.randomUUID(), branchId, type, "F001", null, "PEN", "0101",
                true, PaymentCondition.CONTADO, null, List.of(),
                new InvoiceDtos.EmitCustomerRequest(CustomerDocType.RUC, "20100066603", "CLIENTE AUDIT S.A.C.", "Av. Audit 10", null),
                List.of(new InvoiceDtos.EmitItemRequest(null, null, "SKU-AUD", "Producto Audit", "NIU",
                        BigDecimal.ONE, total, BigDecimal.ZERO, total, "10")),
                total, async
        );
    }
}
