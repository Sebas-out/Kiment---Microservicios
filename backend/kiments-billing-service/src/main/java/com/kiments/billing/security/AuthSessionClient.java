package com.kiments.billing.security;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.config.BillingProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.UUID;

@Component
public class AuthSessionClient {

    public record AuthUserProfile(
            UUID id,
            String firstName,
            String lastName,
            String email,
            String role,
            boolean enabled,
            UUID branchId,
            List<String> permissions
    ) {
        public String fullName() {
            String f = firstName != null ? firstName.trim() : "";
            String l = lastName != null ? lastName.trim() : "";
            String combined = (f + " " + l).trim();
            if (!combined.isEmpty()) {
                return combined;
            }
            return email != null && !email.isBlank() ? email.trim() : null;
        }
    }

    private final RestClient restClient;
    private final String meUri;

    public AuthSessionClient(BillingProperties properties) {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(properties.auth().connectTimeout());
        rf.setReadTimeout(properties.auth().readTimeout());
        this.restClient = RestClient.builder().requestFactory(rf).build();
        this.meUri = properties.auth().meUri();
    }

    public AuthUserProfile validateSession(String jwtTokenValue) {
        try {
            return restClient.get()
                    .uri(meUri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtTokenValue)
                    .retrieve()
                    .body(AuthUserProfile.class);
        } catch (HttpClientErrorException.Unauthorized ex) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_INVALID", "Sesión inválida o revocada en Auth");
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_SERVICE_UNAVAILABLE",
                    "No se pudo verificar la sesión activa en Auth Service");
        }
    }
}
