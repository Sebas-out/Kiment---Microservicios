package com.kiments.billing.security;

import com.kiments.billing.config.BillingProperties;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class BillingJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final BillingProperties properties;
    private final AuthSessionClient authSessionClient;

    public BillingJwtAuthenticationConverter(BillingProperties properties, AuthSessionClient authSessionClient) {
        this.properties = properties;
        this.authSessionClient = authSessionClient;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<String> audiences = jwt.getAudience();
        List<String> allowedAudiences = splitCsv(properties.auth().audience());
        if (audiences == null || allowedAudiences.isEmpty() || audiences.stream().noneMatch(allowedAudiences::contains)) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "Audience no válida para MS-04", null));
        }

        String issuer = jwt.getIssuer() != null ? jwt.getIssuer().toString() : "";
        List<String> allowedIssuers = splitCsv(properties.auth().issuer());
        if (issuer.isBlank() || allowedIssuers.isEmpty() || !allowedIssuers.contains(issuer)) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "Issuer no válido para MS-04", null));
        }

        UUID userId = parseRequiredUuid(jwt.getSubject(), "Subject no es un UUID válido");
        String role = jwt.getClaimAsString("role");
        if (role == null || role.isBlank()) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "Claim role ausente", null));
        }

        List<String> rawPermissions = jwt.getClaimAsStringList("permissions");
        Set<String> permissions = new HashSet<>(rawPermissions != null ? rawPermissions : Collections.emptyList());

        UUID branchId = parseOptionalUuid(jwt.getClaimAsString("branch_id"), "branch_id inválido");
        if (!"ADMIN".equalsIgnoreCase(role) && branchId == null) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "branch_id requerido para rol operativo", null));
        }
        if ("ADMIN".equalsIgnoreCase(role) && branchId != null) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "ADMIN no debe tener branch_id fijo en token", null));
        }

        UUID familyId = parseOptionalUuid(jwt.getClaimAsString("family_id"), null);
        String displayName = resolveDisplayName(jwt);

        if (properties.auth().validateSessionRemotely()) {
            AuthSessionClient.AuthUserProfile remote = authSessionClient.validateSession(jwt.getTokenValue());
            if (remote != null) {
                if (!remote.enabled()) {
                    throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "Usuario deshabilitado en Auth", null));
                }
                role = remote.role();
                if (remote.permissions() != null) {
                    permissions = new HashSet<>(remote.permissions());
                }
                branchId = remote.branchId();
                if (remote.fullName() != null) {
                    displayName = remote.fullName();
                }
            }
        }

        CurrentUser currentUser = new CurrentUser(userId, role, Set.copyOf(permissions), branchId, familyId, displayName, false);
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + role.toUpperCase(Locale.ROOT)));
        for (String permission : permissions) {
            authorities.add(new SimpleGrantedAuthority(permission));
        }

        return new UsernamePasswordAuthenticationToken(currentUser, jwt, authorities);
    }

    private List<String> splitCsv(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private UUID parseRequiredUuid(String raw, String message) {
        if (raw == null || raw.isBlank()) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", message, null));
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", message, null));
        }
    }

    private UUID parseOptionalUuid(String raw, String errorMessage) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            if (errorMessage != null) {
                throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", errorMessage, null));
            }
            return null;
        }
    }

    private String resolveDisplayName(Jwt jwt) {
        String fullName = jwt.getClaimAsString("full_name");
        if (fullName != null && !fullName.isBlank()) {
            return fullName.trim();
        }
        String name = jwt.getClaimAsString("name");
        return (name != null && !name.isBlank()) ? name.trim() : null;
    }
}
