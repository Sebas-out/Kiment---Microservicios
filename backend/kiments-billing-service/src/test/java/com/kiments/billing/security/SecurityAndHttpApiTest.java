package com.kiments.billing.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiments.billing.company.CompanyDtos;
import com.kiments.billing.sunat.config.BoletaDispatchMode;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatConfigDtos;
import com.kiments.billing.sunat.config.SunatEnvironment;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityAndHttpApiTest {

    private static final KeyPair TEST_RSA_KEYS = generateRsaKeys();

    @org.springframework.boot.test.context.TestConfiguration
    static class TestJwtConfig {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return NimbusJwtDecoder.withPublicKey((RSAPublicKey) TEST_RSA_KEYS.getPublic()).build();
        }
    }

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    @Test
    void invoiceRegisterAndExcelRequireReadPermissionAndValidateFilters() throws Exception {
        String admin=issueTestJwt(UUID.randomUUID(),"ADMIN",List.of("INVOICE_READ"),null);
        String noPermission=issueTestJwt(UUID.randomUUID(),"VENTAS",List.of(),UUID.randomUUID());
        mockMvc.perform(get("/api/v1/invoices/register")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/invoices/excel").header("Authorization","Bearer "+noPermission)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/invoices/register").header("Authorization","Bearer "+admin)
                .param("fromDate","1900-01-01").param("toDate","1900-01-01")
                .param("query", "").param("environment", "BETA").param("page", "0").param("size", "10"))
                .andExpect(handler().handlerType(com.kiments.billing.invoice.InvoiceRegisterController.class))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/v1/invoices/excel").header("Authorization","Bearer "+admin)
                .param("fromDate","1900-01-01").param("toDate","1900-01-01"))
                .andExpect(status().isOk()).andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        mockMvc.perform(get("/api/v1/invoices/register").header("Authorization","Bearer "+admin).param("statusGroup","INVALID"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_STATUS_GROUP"));
        mockMvc.perform(get("/api/v1/invoices/register").header("Authorization","Bearer "+admin)
                .param("fromDate","2026-12-03").param("toDate","2026-12-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
    }

    @Test
    void enforcesJwtClaimsRbacAndMasksSecretsInHttpResponses() throws Exception {
        UUID branchA = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1");
        String adminJwt = issueTestJwt(UUID.randomUUID(), "ADMIN", List.of("INVOICE_CREATE", "INVOICE_READ"), null);
        String sellerJwt = issueTestJwt(UUID.randomUUID(), "VENTAS", List.of("INVOICE_CREATE", "INVOICE_READ"), branchA);
        String wrongIssuerJwt = issueCustomJwt("https://evil-issuer", List.of("kiments-api"), UUID.randomUUID(), "ADMIN", List.of("INVOICE_CREATE"), null);

        // Sin token -> 401 ProblemDetail
        mockMvc.perform(get("/api/v1/company"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        // Issuer inválido -> 401
        mockMvc.perform(get("/api/v1/company").header("Authorization", "Bearer " + wrongIssuerJwt))
                .andExpect(status().isUnauthorized());

        // Vendedor no puede crear empresa ni configurar SUNAT -> 403
        var createCompany = new CompanyDtos.CreateCompanyRequest(
                "20601234567", "KIMENTS PERU S.A.C.", "KIMENTS", "KIMENTS",
                "facturacion@kiments.pe", "999888777", "Av. Lima 100",
                "15", "1501", "150101", "150101", "0000", true
        );
        mockMvc.perform(post("/api/v1/company")
                        .header("Authorization", "Bearer " + sellerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createCompany)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Admin configura empresa (si no existe aún) y guarda secreto SOL
        mockMvc.perform(post("/api/v1/company")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(createCompany)));

        // Branding is readable by ordinary authenticated sellers, without configuration access.
        mockMvc.perform(get("/api/v1/branding")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/branding").header("Authorization", "Bearer " + sellerJwt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ruc").value("20601234567"))
                .andExpect(jsonPath("$.name").value("KIMENTS"))
                .andExpect(jsonPath("$.logoStorageKey").doesNotExist())
                .andExpect(jsonPath("$.solPassword").doesNotExist());
        mockMvc.perform(delete("/api/v1/company/logo").header("Authorization", "Bearer " + sellerJwt))
                .andExpect(status().isForbidden());

        var sunatReq = new SunatConfigDtos.UpdateSunatConfigRequest(
                SunatEnvironment.BETA, IntegrationMode.SIMULADO, true,
                "MODDATOS", "SUPER-SECRET-SOL-PASS", false, new BigDecimal("18.00"),
                BoletaDispatchMode.INDIVIDUAL, null, null, "my-client", "SUPER-SECRET-CLIENT", false, null, null, null
        );
        mockMvc.perform(put("/api/v1/sunat/config")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sunatReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasSolPassword").value(true))
                .andExpect(jsonPath("$.hasClientSecret").value(true))
                .andExpect(content().string(not(containsString("SUPER-SECRET-SOL-PASS"))))
                .andExpect(content().string(not(containsString("SUPER-SECRET-CLIENT"))));

        // GET /api/v1/sunat/config tampoco expone secretos
        mockMvc.perform(get("/api/v1/sunat/config")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasSolPassword").value(true))
                .andExpect(content().string(not(containsString("SUPER-SECRET-SOL-PASS"))));

        // OpenAPI y Actuator health accesibles sin exposición indebida
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists());
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());

        // Notas de crédito responden explícitamente 501 CREDIT_NOTE_NOT_SUPPORTED
        mockMvc.perform(post("/api/v1/credit-notes")
                        .header("Authorization", "Bearer " + sellerJwt))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.code").value("CREDIT_NOTE_NOT_SUPPORTED"));
    }

    private static KeyPair generateRsaKeys() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(2048);
            return kpg.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String issueTestJwt(UUID userId, String role, List<String> permissions, UUID branchId) throws Exception {
        return issueCustomJwt("http://localhost:8080", List.of("kiments-api"), userId, role, permissions, branchId);
    }

    private String issueCustomJwt(String issuer, List<String> audience, UUID userId, String role,
                                 List<String> permissions, UUID branchId) throws Exception {
        Instant now = Instant.now();
        var builder = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(userId.toString())
                .audience(audience)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(600)))
                .claim("role", role)
                .claim("permissions", permissions);
        if (branchId != null) {
            builder.claim("branch_id", branchId.toString());
        }
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).keyID("test-key").build();
        SignedJWT jwt = new SignedJWT(header, builder.build());
        jwt.sign(new RSASSASigner((RSAPrivateKey) TEST_RSA_KEYS.getPrivate()));
        return jwt.serialize();
    }
}
