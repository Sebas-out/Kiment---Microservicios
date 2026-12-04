package com.kiments.auth;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jwt.SignedJWT;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Verificación sobre PostgreSQL aislado de permisos granulares V8, claims JWT en login/refresh
 * y directorio autorizado GET /api/v1/branches/directory.
 */
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class BillingIntegrationPreparationTest extends AuthIntegrationScenarios {

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry r) {
    String url = System.getenv("TEST_DB_URL");
    if (!url.matches("jdbc:postgresql://[^/]+/[A-Za-z0-9_]+_test")) {
      throw new IllegalArgumentException(
          "TEST_DB_URL debe apuntar a una base exclusiva terminada en _test");
    }
    r.add("spring.datasource.url", () -> url);
    r.add(
        "spring.datasource.username",
        () -> System.getenv().getOrDefault("TEST_DB_USERNAME", "kiments_test"));
    r.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD", ""));
  }

  @Test
  void verifiesV8PermissionsJwtClaimsLoginRefreshAndBranchDirectory() throws Exception {
    // 1. Verificar Flyway V8 aplicada e idempotente
    Integer v8Applied =
        jdbc.queryForObject(
            "SELECT count(*) FROM auth.flyway_schema_history WHERE version = '8' AND success = true",
            Integer.class);
    assertThat(v8Applied).isEqualTo(1);

    // 2. ADMIN recibe todos los permisos granulares nuevos en login y refresh sin branch_id
    SignedJWT adminJwt = SignedJWT.parse(adminToken);
    List<String> adminPerms = adminJwt.getJWTClaimsSet().getStringListClaim("permissions");
    assertThat(adminPerms)
        .contains(
            "COMPANY_READ",
            "COMPANY_MANAGE",
            "SUNAT_CONFIG_READ",
            "SUNAT_CONFIG_MANAGE",
            "SUNAT_PRODUCTION_ENABLE",
            "FISCAL_SERIES_READ",
            "FISCAL_SERIES_MANAGE",
            "INVOICE_READ",
            "INVOICE_CREATE",
            "INVOICE_VOID",
            "FISCAL_SUMMARY_MANAGE");
    assertThat(adminJwt.getJWTClaimsSet().getStringClaim("branch_id")).isNull();

    // 3. Crear segunda sucursal operativa SIN requerir empresa fiscal configurada
    String branchBJson =
        mvc.perform(
                post("/api/v1/branches")
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        json.writeValueAsString(
                            Map.of(
                                "code", "SUC02",
                                "name", "Sucursal Norte",
                                "address", "Av. Norte 999",
                                "phone", "988777666",
                                "branchType", "VENTA",
                                "enabled", true))))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    UUID branchBId = UUID.fromString(json.readTree(branchBJson).get("id").asText());

    // 4. Sembrar VENTAS, VENTAS_ALMACEN y ALMACEN asignados a testBranchId (Branch A)
    seedUser("VENTAS", "ventas@test.example", "20000001", true);
    seedUser("VENTAS_ALMACEN", "va@test.example", "20000002", true);
    seedUser("ALMACEN", "alm@test.example", "20000003", true);

    JsonNode ventasTokens = login("ventas@test.example", PASSWORD);
    String ventasToken = ventasTokens.get("accessToken").asText();
    SignedJWT ventasJwt = SignedJWT.parse(ventasToken);
    List<String> ventasPerms = ventasJwt.getJWTClaimsSet().getStringListClaim("permissions");
    assertThat(ventasPerms).contains("INVOICE_READ", "INVOICE_CREATE");
    assertThat(ventasPerms)
        .doesNotContain(
            "COMPANY_READ",
            "COMPANY_MANAGE",
            "SUNAT_CONFIG_READ",
            "SUNAT_CONFIG_MANAGE",
            "SUNAT_PRODUCTION_ENABLE",
            "FISCAL_SERIES_READ",
            "FISCAL_SERIES_MANAGE",
            "INVOICE_VOID",
            "FISCAL_SUMMARY_MANAGE");
    assertThat(ventasJwt.getJWTClaimsSet().getStringClaim("branch_id"))
        .isEqualTo(testBranchId.toString());

    // Refresh sigue emitiendo claims íntegros
    String refreshRes =
        mvc.perform(
                post("/api/v1/auth/refresh")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        json.writeValueAsString(
                            Map.of("refreshToken", ventasTokens.get("refreshToken").asText()))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String refreshedAccess = json.readTree(refreshRes).get("accessToken").asText();
    assertThat(SignedJWT.parse(refreshedAccess).getJWTClaimsSet().getStringListClaim("permissions"))
        .contains("INVOICE_READ", "INVOICE_CREATE");

    // VENTAS_ALMACEN y ALMACEN conservan exactamente sus alcances
    SignedJWT vaJwt =
        SignedJWT.parse(login("va@test.example", PASSWORD).get("accessToken").asText());
    assertThat(vaJwt.getJWTClaimsSet().getStringListClaim("permissions"))
        .contains("INVOICE_READ", "INVOICE_CREATE")
        .doesNotContain("COMPANY_MANAGE", "SUNAT_CONFIG_MANAGE");

    SignedJWT almJwt =
        SignedJWT.parse(login("alm@test.example", PASSWORD).get("accessToken").asText());
    assertThat(almJwt.getJWTClaimsSet().getStringListClaim("permissions"))
        .doesNotContain("INVOICE_READ", "INVOICE_CREATE", "COMPANY_MANAGE", "SUNAT_CONFIG_MANAGE");

    // 5. Directorio de sucursales sin exposición administrativa ni ampliación de alcance
    mvc.perform(get("/api/v1/branches/directory")).andExpect(status().isUnauthorized());

    // Vendedor NO puede usar endpoint administrativo GET /api/v1/branches
    mvc.perform(get("/api/v1/branches").header("Authorization", "Bearer " + refreshedAccess))
        .andExpect(status().isForbidden());

    // Vendedor NO puede ampliar alcance pasando ?branchId=branchBId
    mvc.perform(
            get("/api/v1/branches/directory")
                .param("branchId", branchBId.toString())
                .header("Authorization", "Bearer " + refreshedAccess))
        .andExpect(status().isForbidden());

    // Vendedor recibe únicamente su sucursal con campos de directorio mínimos (sin address/phone/email)
    String sellerDirRes =
        mvc.perform(
                get("/api/v1/branches/directory")
                    .header("Authorization", "Bearer " + refreshedAccess))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.content[0].id").value(testBranchId.toString()))
            .andExpect(jsonPath("$.content[0].address").doesNotExist())
            .andExpect(jsonPath("$.content[0].phone").doesNotExist())
            .andExpect(jsonPath("$.content[0].email").doesNotExist())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(sellerDirRes).doesNotContain(branchBId.toString());

    // ADMIN recibe ambas sucursales paginadas
    mvc.perform(
            get("/api/v1/branches/directory")
                .param("page", "0")
                .param("size", "10")
                .header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(2));
  }
}
