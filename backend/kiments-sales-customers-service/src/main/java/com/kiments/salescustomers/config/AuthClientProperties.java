package com.kiments.salescustomers.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
@ConfigurationProperties(prefix = "app.auth")
public class AuthClientProperties {

    private String issuer = "https://kiments-auth-service";
    private String audience = "kiments-api,kiments-auth";
    private String meUri = "http://localhost:8080/api/v1/auth/me";
    private boolean validateSessionRemotely = false;
    private long connectTimeoutMs = 3000;
    private long readTimeoutMs = 5000;

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public String getAudience() {
        return audience;
    }

    public void setAudience(String audience) {
        this.audience = audience;
    }

    public String getMeUri() {
        return meUri;
    }

    public void setMeUri(String meUri) {
        this.meUri = meUri;
    }

    public boolean isValidateSessionRemotely() {
        return validateSessionRemotely;
    }

    public void setValidateSessionRemotely(boolean validateSessionRemotely) {
        this.validateSessionRemotely = validateSessionRemotely;
    }

    public long getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(long connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public long getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(long readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    public Duration getConnectTimeout() {
        return Duration.ofMillis(connectTimeoutMs);
    }

    public Duration getReadTimeout() {
        return Duration.ofMillis(readTimeoutMs);
    }
}
