package com.kiments.salescustomers.security;

import com.kiments.salescustomers.config.AuthClientProperties;
import com.kiments.salescustomers.ports.auth.AuthClientPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class SalesJwtAuthenticationConverterTest {

    @Mock
    private AuthClientPort authClient;

    private AuthClientProperties properties;
    private SalesJwtAuthenticationConverter converter;

    @BeforeEach
    void setUp() {
        properties = new AuthClientProperties();
        properties.setIssuer("https://kiments-auth-service");
        properties.setAudience("kiments-api,kiments-auth");
        properties.setValidateSessionRemotely(false);

        converter = new SalesJwtAuthenticationConverter(properties, authClient);
    }

    @Test
    @DisplayName("Debe rechazar token si el Issuer no coincide exactamente")
    void testRejectMismatchedIssuer() {
        Jwt jwt = new Jwt(
                "token-val",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of(
                        "iss", "http://evil-issuer.com",
                        "aud", List.of("kiments-api"),
                        "sub", UUID.randomUUID().toString(),
                        "role", "ADMIN"
                )
        );

        OAuth2AuthenticationException ex = assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(jwt));
        assertTrue(ex.getMessage().contains("Issuer no válido"));
    }

    @Test
    @DisplayName("Debe rechazar token si la Audience no está permitida")
    void testRejectInvalidAudience() {
        Jwt jwt = new Jwt(
                "token-val",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of(
                        "iss", "https://kiments-auth-service",
                        "aud", List.of("other-system"),
                        "sub", UUID.randomUUID().toString(),
                        "role", "ADMIN"
                )
        );

        OAuth2AuthenticationException ex = assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(jwt));
        assertTrue(ex.getMessage().contains("Audience no válida"));
    }

    @Test
    @DisplayName("Rol operativo debe tener branch_id obligatorio en token")
    void testOperationalRoleRequiresBranchId() {
        Jwt jwt = new Jwt(
                "token-val",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of(
                        "iss", "https://kiments-auth-service",
                        "aud", List.of("kiments-api"),
                        "sub", UUID.randomUUID().toString(),
                        "role", "VENTAS",
                        "permissions", List.of("SALE_CREATE")
                )
        );

        OAuth2AuthenticationException ex = assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(jwt));
        assertTrue(ex.getMessage().contains("branch_id requerido para usuarios operativos"));
    }

    @Test
    @DisplayName("Token válido de cajero se convierte a UsernamePasswordAuthenticationToken con permisos")
    void testValidTokenConvertedCorrectly() {
        UUID userId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();

        Jwt jwt = new Jwt(
                "token-val",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of(
                        "iss", "https://kiments-auth-service",
                        "aud", List.of("kiments-api"),
                        "sub", userId.toString(),
                        "role", "VENTAS",
                        "branch_id", branchId.toString(),
                        "permissions", List.of("SALE_CREATE", "CUSTOMER_READ")
                )
        );

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertNotNull(auth);
        assertTrue(auth.getPrincipal() instanceof CurrentUser);
        CurrentUser user = (CurrentUser) auth.getPrincipal();
        assertEquals(userId, user.userId());
        assertEquals("VENTAS", user.role());
        assertEquals(branchId, user.branchId());
        assertTrue(user.hasPermission("SALE_CREATE"));
        assertTrue(user.hasPermission("CUSTOMER_READ"));
    }

    @Test
    @DisplayName("Si validateSessionRemotely está activo, CurrentUser conserva displayName obtenido desde /auth/me")
    void testRemoteValidationPopulatesDisplayName() {
        properties.setValidateSessionRemotely(true);
        UUID userId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();

        Jwt jwt = new Jwt(
                "token-val",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of(
                        "iss", "https://kiments-auth-service",
                        "aud", List.of("kiments-api"),
                        "sub", userId.toString(),
                        "role", "VENTAS",
                        "branch_id", branchId.toString(),
                        "permissions", List.of("SALE_CREATE")
                )
        );

        org.mockito.Mockito.when(authClient.validateSession("token-val"))
                .thenReturn(new AuthClientPort.AuthUserProfile(userId, "Lucía", "Vargas", "lucia@kiments.pe", "VENTAS", true, branchId, List.of("SALE_CREATE")));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        CurrentUser user = (CurrentUser) auth.getPrincipal();
        assertEquals("Lucía Vargas", user.displayName());
    }
}
