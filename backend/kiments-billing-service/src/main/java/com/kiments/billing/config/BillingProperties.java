package com.kiments.billing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public record BillingProperties(
        Auth auth,
        Ms03 ms03,
        Crypto crypto,
        Storage storage,
        Sunat sunat,
        Worker worker,
        String corsOrigins
) {
    public record Auth(
            String issuer,
            String audience,
            String meUri,
            boolean validateSessionRemotely,
            long connectTimeoutMs,
            long readTimeoutMs
    ) {
        public Duration connectTimeout() {
            return Duration.ofMillis(connectTimeoutMs > 0 ? connectTimeoutMs : 3000);
        }

        public Duration readTimeout() {
            return Duration.ofMillis(readTimeoutMs > 0 ? readTimeoutMs : 5000);
        }
    }

    public record Ms03(
            String baseUri,
            boolean callbackEnabled,
            String serviceToken,
            long connectTimeoutMs,
            long readTimeoutMs
    ) {}

    public record Crypto(
            String masterKeyBase64,
            String keyId
    ) {}

    public record Storage(
            String baseDir,
            long maxLogoSizeBytes,
            long maxCertificateSizeBytes
    ) {}

    public record Sunat(
            boolean productionDeploymentAllowed,
            String betaBillUrl,
            String prodBillUrl,
            String prodConsultUrl,
            long connectTimeoutMs,
            long readTimeoutMs,
            BigDecimal boletaMinimumDniThreshold,
            int voidDeadlineDays,
            int summaryDeadlineDays,
            int facturaDeadlineDays,
            int boletaIndividualDeadlineDays,
            int deadlineWarningHours
    ) {
        @org.springframework.boot.context.properties.bind.ConstructorBinding
        public Sunat {}
        /** Constructor de compatibilidad para pruebas existentes. */
        public Sunat(
                boolean productionDeploymentAllowed,
                String betaBillUrl,
                String prodBillUrl,
                String prodConsultUrl,
                long connectTimeoutMs,
                long readTimeoutMs,
                BigDecimal boletaMinimumDniThreshold,
                int voidDeadlineDays,
                int summaryDeadlineDays) {
            this(productionDeploymentAllowed, betaBillUrl, prodBillUrl, prodConsultUrl,
                    connectTimeoutMs, readTimeoutMs, boletaMinimumDniThreshold,
                    voidDeadlineDays, summaryDeadlineDays, 3, 5, 24);
        }

        public int effectiveFacturaDeadlineDays() {
            return facturaDeadlineDays > 0 ? facturaDeadlineDays : 3;
        }

        public int effectiveBoletaIndividualDeadlineDays() {
            return boletaIndividualDeadlineDays > 0 ? boletaIndividualDeadlineDays : 5;
        }

        public int effectiveSummaryDeadlineDays() {
            return summaryDeadlineDays > 0 ? summaryDeadlineDays : 7;
        }

        public int effectiveVoidDeadlineDays() {
            return voidDeadlineDays > 0 ? voidDeadlineDays : 7;
        }

        public int effectiveDeadlineWarningHours() {
            return deadlineWarningHours > 0 ? deadlineWarningHours : 24;
        }
    }

    public record Worker(
            boolean enabled,
            long pollDelayMs,
            long lockDurationSeconds,
            int maxAttempts,
            List<Long> initialRetryDelaysSeconds,
            long spacedRetryDelaySeconds,
            long jitterMaxSeconds,
            int maxRecoveryHours,
            int batchSize,
            int maxConcurrentDispatches,
            int circuitFailureThreshold,
            long circuitOpenSeconds,
            int circuitHalfOpenSuccessThreshold
    ) {
        @org.springframework.boot.context.properties.bind.ConstructorBinding
        public Worker {}
        /** Constructor de compatibilidad para pruebas existentes. */
        public Worker(boolean enabled, long pollDelayMs, long lockDurationSeconds, int maxAttempts) {
            this(enabled, pollDelayMs, lockDurationSeconds, maxAttempts,
                    List.of(60L, 300L, 900L), 3600L, 15L, 168, 10, 4, 5, 300L, 2);
        }

        public List<Long> effectiveInitialRetryDelaysSeconds() {
            return (initialRetryDelaysSeconds != null && !initialRetryDelaysSeconds.isEmpty())
                    ? initialRetryDelaysSeconds
                    : List.of(60L, 300L, 900L);
        }

        public long effectiveSpacedRetryDelaySeconds() {
            return spacedRetryDelaySeconds > 0 ? spacedRetryDelaySeconds : 3600L;
        }

        public long effectiveJitterMaxSeconds() {
            return jitterMaxSeconds >= 0 ? jitterMaxSeconds : 15L;
        }

        public int effectiveMaxRecoveryHours() {
            return maxRecoveryHours > 0 ? maxRecoveryHours : 168;
        }

        public int effectiveBatchSize() {
            return batchSize > 0 ? batchSize : 10;
        }

        public int effectiveMaxConcurrentDispatches() {
            return maxConcurrentDispatches > 0 ? maxConcurrentDispatches : 4;
        }

        public int effectiveCircuitFailureThreshold() {
            return circuitFailureThreshold > 0 ? circuitFailureThreshold : 5;
        }

        public long effectiveCircuitOpenSeconds() {
            return circuitOpenSeconds > 0 ? circuitOpenSeconds : 300L;
        }

        public int effectiveCircuitHalfOpenSuccessThreshold() {
            return circuitHalfOpenSuccessThreshold > 0 ? circuitHalfOpenSuccessThreshold : 2;
        }
    }
}
