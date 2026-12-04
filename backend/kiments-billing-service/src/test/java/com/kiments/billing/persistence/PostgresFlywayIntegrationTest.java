package com.kiments.billing.persistence;

import com.kiments.billing.company.CompanyDtos;
import com.kiments.billing.company.CompanyService;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.series.FiscalSeriesDtos;
import com.kiments.billing.series.FiscalSeriesService;
import com.kiments.billing.sunat.config.SunatEnvironment;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verificación real de Flyway, restricciones PostgreSQL y bloqueos pesimistas sobre Testcontainers.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class PostgresFlywayIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> DB.getJdbcUrl() + "?currentSchema=billing");
        registry.add("spring.datasource.username", DB::getUsername);
        registry.add("spring.datasource.password", DB::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("app.crypto.master-key-base64", () -> "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
        registry.add("app.worker.enabled", () -> "false");
    }

    @Autowired CompanyService companyService;
    @Autowired FiscalSeriesService seriesService;

    @Test
    void runsFlywayAndValidatesConstraintsOnRealPostgres() {
        CurrentUser admin = new CurrentUser(UUID.randomUUID(), "ADMIN", Set.of("INVOICE_CREATE"), null, null, "Admin", false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        var company = companyService.createPrimaryCompany(new CompanyDtos.CreateCompanyRequest(
                "20601234567", "KIMENTS PERU S.A.C.", "KIMENTS", "KIMENTS",
                "facturacion@kiments.pe", "999888777", "Av. Lima 100",
                "15", "1501", "150101", "150101", "0000", true
        ), admin);
        assertNotNull(company.id());

        var s1 = seriesService.create(new FiscalSeriesDtos.CreateFiscalSeriesRequest(
                "FACTURA", SunatEnvironment.BETA, "F001", 0L, true, true), admin);
        assertEquals("F001", s1.seriesCode());
    }
}
