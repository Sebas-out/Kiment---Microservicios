package com.kiments.billing.security;

import com.kiments.billing.config.BillingProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Autenticación servicio-a-servicio (por ejemplo MS-03 Ventas -> MS-04 Facturación)
 * mediante cabecera X-Service-Token cuando no hay JWT de usuario final.
 * Solo concede alcance operativo limitado (INVOICE_CREATE, INVOICE_READ), nunca permisos administrativos.
 */
@Component
public class ServiceTokenAuthenticationFilter extends OncePerRequestFilter {

    public static final String SERVICE_TOKEN_HEADER = "X-Service-Token";
    private static final UUID SERVICE_PRINCIPAL_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private final BillingProperties properties;

    public ServiceTokenAuthenticationFilter(BillingProperties properties) {
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");
        String serviceToken = request.getHeader(SERVICE_TOKEN_HEADER);
        String configuredToken = properties.ms03() != null ? properties.ms03().serviceToken() : null;

        if ((authHeader == null || authHeader.isBlank())
                && isAllowedServicePath(request)
                && serviceToken != null && !serviceToken.isBlank()
                && configuredToken != null && !configuredToken.isBlank()
                && MessageDigest.isEqual(
                        serviceToken.getBytes(StandardCharsets.UTF_8),
                        configuredToken.getBytes(StandardCharsets.UTF_8))) {

            CurrentUser serviceUser = new CurrentUser(
                    SERVICE_PRINCIPAL_ID,
                    "INTERNAL_SERVICE",
                    Set.of("INVOICE_CREATE", "INVOICE_READ"),
                    null,
                    null,
                    "MS-03-SALES-SERVICE",
                    true
            );
            var authorities = List.of(
                    new SimpleGrantedAuthority("ROLE_INTERNAL_SERVICE"),
                    new SimpleGrantedAuthority("INVOICE_CREATE"),
                    new SimpleGrantedAuthority("INVOICE_READ")
            );
            var authentication = new UsernamePasswordAuthenticationToken(serviceUser, null, authorities);
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Limita el uso de X-Service-Token exclusivamente a las rutas de integración MS-03
     * (emisión/consulta de comprobantes y verificación de sucursal fiscal), impidiendo
     * su uso sobre configuración de empresa, credenciales SUNAT, series, resúmenes o bajas.
     */
    private boolean isAllowedServicePath(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path == null) {
            return false;
        }
        if ("/api/v1/invoices".equals(path) || path.startsWith("/api/v1/invoices/")) {
            return "GET".equals(request.getMethod()) ||
                    ("POST".equals(request.getMethod()) && "/api/v1/invoices/emit".equals(path));
        }
        return "GET".equalsIgnoreCase(request.getMethod())
                && path.startsWith("/api/v1/branches/")
                && path.endsWith("/fiscal-settings");
    }
}
