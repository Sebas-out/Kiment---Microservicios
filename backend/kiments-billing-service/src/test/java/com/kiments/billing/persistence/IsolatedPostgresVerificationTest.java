package com.kiments.billing.persistence;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.IdempotencyService;
import com.kiments.billing.company.CompanyDtos;
import com.kiments.billing.company.CompanyRepository;
import com.kiments.billing.company.CompanyService;
import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.crypto.SecretEncryptionService;
import com.kiments.billing.crypto.StorageService;
import com.kiments.billing.integration.Ms03CallbackClient;
import com.kiments.billing.invoice.*;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.series.FiscalDocumentType;
import com.kiments.billing.series.FiscalSeriesDtos;
import com.kiments.billing.series.FiscalSeriesRepository;
import com.kiments.billing.series.FiscalSeriesService;
import com.kiments.billing.sunat.client.SunatGatewayPort;
import com.kiments.billing.sunat.config.BoletaDispatchMode;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatConfigDtos;
import com.kiments.billing.sunat.config.SunatConfigService;
import com.kiments.billing.sunat.config.SunatEnvironment;
import com.kiments.billing.worker.OutboxJob;
import com.kiments.billing.worker.OutboxJobRepository;
import com.kiments.billing.worker.OutboxTxService;
import com.kiments.billing.worker.OutboxWorker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verificación exhaustiva contra una instancia PostgreSQL 17 aislada y desechable
 * (puerto 55432, base kiments_billing_isolated, nunca kiments_db).
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "ISOLATED_PG_URL", matches = "jdbc:postgresql://(127\\.0\\.0\\.1|localhost):55432/.*")
class IsolatedPostgresVerificationTest {

    @TestConfiguration
    static class StubJwtConfig {
        @Bean
        @Primary
        JwtDecoder isolatedPgJwtDecoder() {
            return token -> Jwt.withTokenValue(token).header("alg", "none").claim("sub", UUID.randomUUID().toString()).build();
        }
    }

    @BeforeAll
    static void verifySafeIsolatedTarget() {
        String url = System.getenv("ISOLATED_PG_URL");
        assertNotNull(url, "ISOLATED_PG_URL es requerido");
        assertTrue(url.contains(":55432/") && !url.contains("kiments_db"),
                "Protección de base real: la URL debe apuntar únicamente al clúster aislado en puerto 55432");
    }

    @DynamicPropertySource
    static void registerPgProperties(DynamicPropertyRegistry registry) {
        String url = System.getenv("ISOLATED_PG_URL");
        if (url != null) {
            registry.add("spring.datasource.url", () -> url);
            registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("ISOLATED_PG_USER", "kiments_billing"));
            registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("ISOLATED_PG_PASSWORD", "billing_test_pass"));
            registry.add("spring.flyway.enabled", () -> "true");
            registry.add("spring.flyway.schemas", () -> "billing");
            registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
            registry.add("spring.jpa.properties.hibernate.default_schema", () -> "billing");
            registry.add("app.crypto.master-key-base64", () -> "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
            registry.add("app.storage.base-dir", () -> "target/test-storage-pg");
            registry.add("app.worker.enabled", () -> "false");
            registry.add("app.sunat.production-deployment-allowed", () -> "false");
        }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired CompanyService companyService;
    @Autowired CompanyRepository companyRepository;
    @Autowired SunatConfigService sunatConfigService;
    @Autowired FiscalSeriesService seriesService;
    @Autowired FiscalSeriesRepository seriesRepository;
    @Autowired InvoiceEmissionService emissionService;
    @Autowired InvoicePersistenceTxService txService;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired OutboxJobRepository outboxRepository;
    @Autowired DailySummaryRepository summaryRepository;
    @Autowired VoidCommunicationRepository voidRepository;
    @Autowired OutboxTxService outboxTxService;
    @Autowired SecretEncryptionService encryptionService;
    @Autowired StorageService storageService;
    @Autowired SunatGatewayPort sunatGateway;
    @Autowired DailySummaryTxService summaryTxService;
    @Autowired VoidCommunicationTxService voidTxService;
    @Autowired Ms03CallbackClient ms03CallbackClient;
    @Autowired BillingProperties properties;

    @AfterEach
    void cleanContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void verifiesFlywayConstraintsConcurrencyIdempotencyOutboxRecoveryAndIsolation() throws Exception {
        // 1. Verificar Flyway aplicó V1 desde BD vacía en esquema billing
        Integer appliedMigrations = jdbc.queryForObject(
                "SELECT count(*) FROM billing.flyway_schema_history WHERE success = true AND version = '1'",
                Integer.class);
        assertEquals(1, appliedMigrations, "Flyway V1 debe estar aplicada en esquema billing");

        CurrentUser admin = setAdminContext();
        UUID branchId = UUID.fromString("11111111-1111-1111-1111-111111111111");

        companyService.createPrimaryCompany(new CompanyDtos.CreateCompanyRequest(
                "20601234567", "KIMENTS PG TEST S.A.C.", "KIMENTS", "KIMENTS",
                "pgtest@kiments.pe", "999111222", "Av. Real 456",
                "15", "1501", "150101", "150101", "0000", true
        ), admin);

        companyService.upsertBranchFiscalSetting(branchId,
                new CompanyDtos.UpsertBranchFiscalSettingRequest("0001", "Sucursal PG", "150101", true), admin);

        sunatConfigService.upsertConfig(new SunatConfigDtos.UpdateSunatConfigRequest(
                SunatEnvironment.BETA, IntegrationMode.SIMULADO, true,
                "MODDATOS", "MODDATOS", false, new BigDecimal("18.00"),
                BoletaDispatchMode.INDIVIDUAL, null, null, null, null, false, null, null, null
        ), admin);

        // 2. Verificar constraints CHECK e índices únicos parciales en PostgreSQL real
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO billing.companies (id, singleton_key, ruc, business_name, trade_name, email, phone, " +
                "fiscal_address, department, province, district, ubigeo, establishment_code, electronic_enabled, created_by, updated_by) " +
                "VALUES (gen_random_uuid(), 'SECOND', 'INVALID_RUC', 'Bad', 'Bad', 'a@b.pe', '123', 'Dir', '15', '1501', '150101', '150101', '0000', true, 'u', 'u')"
        ), "Constraint ck_companies_ruc debe rechazar RUC inválido");

        // Aislamiento de ambientes: F001 en BETA y F001 en PRODUCCION coexisten sin colisión
        seriesService.create(new FiscalSeriesDtos.CreateFiscalSeriesRequest(
                "FACTURA", SunatEnvironment.BETA, "F001", 0L, true, true), admin);
        seriesService.create(new FiscalSeriesDtos.CreateFiscalSeriesRequest(
                "FACTURA", SunatEnvironment.PRODUCCION, "F001", 0L, true, true), admin);

        // Índice único parcial uq_active_series_default impide dos series predeterminadas activas
        UUID companyId = companyRepository.findPrimary().orElseThrow().getId();
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO billing.fiscal_series (id, company_id, environment, document_type, series_code, last_number, is_default, enabled) " +
                "VALUES (gen_random_uuid(), ?, 'BETA', 'FACTURA', 'F002', 0, true, true)", companyId
        ), "Índice parcial uq_active_series_default debe bloquear doble default activa");

        // 3. Asignación concurrente de correlativos con 10 hilos reales contra PESSIMISTIC_WRITE (FOR UPDATE)
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<InvoiceDtos.InvoiceResponse>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                setAdminContext();
                try {
                    startGate.await();
                    var req = buildFacturaRequest(branchId, UUID.randomUUID(), new BigDecimal("118.00"), false);
                    return emissionService.emit(req, "pg-conc-" + idx + "-" + UUID.randomUUID(), admin).response();
                } finally {
                    SecurityContextHolder.clearContext();
                }
            }));
        }
        startGate.countDown();

        List<Long> correlatives = new ArrayList<>();
        for (Future<InvoiceDtos.InvoiceResponse> f : futures) {
            correlatives.add(f.get(30, TimeUnit.SECONDS).correlativeNumber());
        }
        pool.shutdownNow();

        Collections.sort(correlatives);
        assertEquals(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L), correlatives,
                "10 hilos concurrentes bajo FOR UPDATE en PostgreSQL deben producir correlativos contiguos 1..10 sin duplicados");

        var seriesAfterConc = seriesRepository.findByCompanyIdAndEnvironmentOrderByDocumentTypeAscSeriesCodeAsc(
                        companyId, SunatEnvironment.BETA).stream()
                .filter(s -> s.getDocumentType() == FiscalDocumentType.FACTURA)
                .findFirst().orElseThrow();
        assertEquals(10L, seriesAfterConc.getLastNumber());

        // 4. Rollback ante fallo después de validaciones: no quema el correlativo 11
        UUID failingSale = UUID.randomUUID();
        var badReq = new InvoiceDtos.EmitInvoiceRequest(
                failingSale, branchId, InvoiceType.FACTURA, "F001", null, "PEN", "0101",
                true, PaymentCondition.CONTADO, null, List.of(),
                new InvoiceDtos.EmitCustomerRequest(CustomerDocType.RUC, "20100066603", "CLIENTE", "Lima", null),
                List.of(new InvoiceDtos.EmitItemRequest(null, null, "SKU-1", "Item", "NIU", BigDecimal.ONE,
                        new BigDecimal("118.00"), BigDecimal.ZERO, new BigDecimal("118.00"), "10")),
                new BigDecimal("999.99"), false
        );
        ApiException mismatchEx = assertThrows(ApiException.class,
                () -> emissionService.emit(badReq, "pg-fail-rollback", admin));
        assertEquals("COMMERCIAL_TOTALS_MISMATCH", mismatchEx.getErrorCode());

        // 5. Idempotencia + conflicto 409 de payload + unicidad por saleId
        UUID idempSale = UUID.randomUUID();
        String idempKey = "pg-idemp-" + UUID.randomUUID();
        var req11 = buildFacturaRequest(branchId, idempSale, new BigDecimal("118.00"), false);
        var res11a = emissionService.emit(req11, idempKey, admin).response();
        assertEquals(11L, res11a.correlativeNumber(), "Fallo previo no debe quemar correlativo 11");

        var res11b = emissionService.emit(req11, idempKey, admin).response();
        assertEquals(res11a.id(), res11b.id(), "Misma clave + payload debe reproducir exactamente el mismo comprobante");

        var conflictPayload = buildFacturaRequest(branchId, idempSale, new BigDecimal("236.00"), false);
        ApiException conflictEx = assertThrows(ApiException.class,
                () -> emissionService.emit(conflictPayload, idempKey, admin));
        assertEquals("IDEMPOTENCY_KEY_CONFLICT", conflictEx.getErrorCode());

        ApiException dupSaleEx = assertThrows(ApiException.class,
                () -> emissionService.emit(req11, "pg-different-key-" + UUID.randomUUID(), admin));
        assertEquals("SALE_ALREADY_HAS_ACTIVE_INVOICE", dupSaleEx.getErrorCode());

        // 6. Outbox con dos workers compitiendo + recuperación de lock vencido
        List<UUID> asyncInvoiceIds = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            var asyncReq = buildFacturaRequest(branchId, UUID.randomUUID(), new BigDecimal("118.00"), true);
            var asyncRes = emissionService.emit(asyncReq, "pg-async-" + i + "-" + UUID.randomUUID(), admin);
            assertTrue(asyncRes.acceptedAsync());
            assertEquals(InvoiceStatus.PENDING, asyncRes.response().status());
            asyncInvoiceIds.add(asyncRes.response().id());
        }

        OutboxWorker workerA = new OutboxWorker(
                outboxTxService, outboxRepository, invoiceRepository, summaryRepository, voidRepository,
                sunatConfigService, encryptionService, storageService, sunatGateway,
                txService, summaryTxService, voidTxService, ms03CallbackClient, properties, "pg-worker-A");
        OutboxWorker workerB = new OutboxWorker(
                outboxTxService, outboxRepository, invoiceRepository, summaryRepository, voidRepository,
                sunatConfigService, encryptionService, storageService, sunatGateway,
                txService, summaryTxService, voidTxService, ms03CallbackClient, properties, "pg-worker-B");

        ExecutorService workerPool = Executors.newFixedThreadPool(2);
        CountDownLatch wGate = new CountDownLatch(1);
        Future<Integer> fa = workerPool.submit(() -> { wGate.await(); return workerA.processAvailableBatch(3); });
        Future<Integer> fb = workerPool.submit(() -> { wGate.await(); return workerB.processAvailableBatch(3); });
        wGate.countDown();
        int doneA = fa.get(20, TimeUnit.SECONDS);
        int doneB = fb.get(20, TimeUnit.SECONDS);
        workerPool.shutdownNow();
        // Procesar si hubiera remanente por límite batch=3 cuando un worker termina antes
        int remaining = workerA.processAvailableBatch(10) + workerB.processAvailableBatch(10);
        assertEquals(6, doneA + doneB + remaining);

        for (UUID invId : asyncInvoiceIds) {
            Invoice reloaded = invoiceRepository.findById(invId).orElseThrow();
            assertEquals(InvoiceStatus.ACCEPTED, reloaded.getStatus(), "Worker debe haber aceptado comprobante async");
        }

        // Simular trabajo huérfano con lock vencido de instancia caída ("crashed-worker")
        var staleAsync = emissionService.emit(
                buildFacturaRequest(branchId, UUID.randomUUID(), new BigDecimal("118.00"), true),
                "pg-stale-" + UUID.randomUUID(), admin);
        UUID staleInvId = staleAsync.response().id();
        OutboxJob staleJob = outboxRepository.findByAggregateIdOrderByCreatedAtDesc(staleInvId).get(0);
        jdbc.update("UPDATE billing.outbox_jobs SET status = 'LOCKED', locked_by = 'crashed-worker', " +
                        "locked_until = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(120)), staleJob.getId());

        int recovered = workerB.processAvailableBatch(10);
        assertTrue(recovered >= 1, "Worker B debe liberar y reclamar lock vencido de crashed-worker");
        assertEquals(InvoiceStatus.ACCEPTED, invoiceRepository.findById(staleInvId).orElseThrow().getStatus());
        assertEquals("COMPLETED",
                jdbc.queryForObject("SELECT status FROM billing.outbox_jobs WHERE id = ?", String.class, staleJob.getId()));
    }

    private CurrentUser setAdminContext() {
        CurrentUser admin = new CurrentUser(
                UUID.fromString("99999999-9999-9999-9999-999999999999"),
                "ADMIN",
                Set.of("COMPANY_MANAGE", "SUNAT_CONFIG_MANAGE", "FISCAL_SERIES_MANAGE", "INVOICE_CREATE", "INVOICE_READ"),
                null, null, "PG Admin", false
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        return admin;
    }

    private InvoiceDtos.EmitInvoiceRequest buildFacturaRequest(UUID branchId, UUID saleId, BigDecimal total, boolean async) {
        return new InvoiceDtos.EmitInvoiceRequest(
                saleId, branchId, InvoiceType.FACTURA, "F001", null, "PEN", "0101",
                true, PaymentCondition.CONTADO, null, List.of(),
                new InvoiceDtos.EmitCustomerRequest(CustomerDocType.RUC, "20100066603", "CLIENTE DEMO S.A.C.", "Av. Demo 123", null),
                List.of(new InvoiceDtos.EmitItemRequest(
                        null, null, "SKU-PG", "Producto PG", "NIU",
                        BigDecimal.ONE, total, BigDecimal.ZERO, total, "10")),
                total, async
        );
    }
}
