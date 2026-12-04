package com.kiments.billing.worker;

import com.kiments.billing.config.BillingProperties;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Calcula la programación de reintentos y recuperación espaciada en caídas prolongadas (>=24h).
 *
 * <p>Los intervalos de la fase inicial (por defecto ~1m, 5m, 15m) y de la fase espaciada (60m)
 * son decisiones operativas del sistema contadas desde el instante del último intento ({@code lastAttemptAt}),
 * nunca reglas normativas de SUNAT.
 */
@Service
public class RecoveryPolicyCalculator {

    public enum RecoveryPhase {
        INITIAL,
        SPACED,
        RECONCILE_ONLY,
        PAUSED_CONFIG,
        PAUSED_DEADLINE,
        MANUAL_REVIEW_REQUIRED
    }

    public record NextScheduleDecision(
            RecoveryPhase phase,
            int nextBatchCount,
            Instant nextRunAt,
            boolean exceededMaxRecoveryWindow,
            boolean requiresAttention
    ) {}

    private final BillingProperties properties;
    private final Clock clock;

    public RecoveryPolicyCalculator(BillingProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * @param completedAttemptInCycle número de intentos acumulados tras registrar el fallo actual (>= 1).
     * @param currentBatches          tandas previas registradas en el job.
     * @param jobCreatedAt            instante de creación original del trabajo pendiente.
     * @param retryAfterSeconds       cabecera Retry-After opcional y acotada entregada por el proveedor.
     * @param reconcileOnly           true si el documento está UNKNOWN y solo debe conciliarse (nunca sendBill automático).
     */
    public NextScheduleDecision computeNextSchedule(
            int completedAttemptInCycle,
            int currentBatches,
            Instant jobCreatedAt,
            Long retryAfterSeconds,
            boolean reconcileOnly) {

        Instant now = clock.instant();
        var workerCfg = properties.worker();
        List<Long> initialDelays = workerCfg != null
                ? workerCfg.effectiveInitialRetryDelaysSeconds()
                : List.of(60L, 300L, 900L);
        long spacedSeconds = workerCfg != null ? workerCfg.effectiveSpacedRetryDelaySeconds() : 3600L;
        long maxJitter = workerCfg != null ? workerCfg.effectiveJitterMaxSeconds() : 15L;
        int maxRecoveryHours = workerCfg != null ? workerCfg.effectiveMaxRecoveryHours() : 168;

        Duration totalAge = jobCreatedAt != null ? Duration.between(jobCreatedAt, now) : Duration.ZERO;
        if (totalAge.toHours() >= maxRecoveryHours) {
            return new NextScheduleDecision(
                    reconcileOnly ? RecoveryPhase.RECONCILE_ONLY : RecoveryPhase.SPACED,
                    currentBatches,
                    now.plusSeconds(spacedSeconds),
                    true,
                    true
            );
        }

        long baseDelaySeconds;
        RecoveryPhase nextPhase;
        int nextBatches = currentBatches;

        int retryIndex = Math.max(0, completedAttemptInCycle - 1);
        if (retryIndex < initialDelays.size()) {
            baseDelaySeconds = initialDelays.get(retryIndex);
            nextPhase = reconcileOnly ? RecoveryPhase.RECONCILE_ONLY : RecoveryPhase.INITIAL;
        } else {
            // Fin de la tanda rápida -> pasa a recuperación espaciada cada 60 min (configurable) sin abandonar el documento
            baseDelaySeconds = spacedSeconds;
            nextPhase = reconcileOnly ? RecoveryPhase.RECONCILE_ONLY : RecoveryPhase.SPACED;
            if (retryIndex == initialDelays.size()) {
                nextBatches = currentBatches + 1;
            }
        }

        if (retryAfterSeconds != null && retryAfterSeconds > baseDelaySeconds) {
            baseDelaySeconds = retryAfterSeconds;
        }

        long jitter = maxJitter > 0 ? ThreadLocalRandom.current().nextLong(0, maxJitter + 1) : 0L;
        Instant nextRunAt = now.plusSeconds(baseDelaySeconds + jitter);
        boolean attentionNeeded = (nextBatches > 0) || reconcileOnly;

        return new NextScheduleDecision(nextPhase, nextBatches, nextRunAt, false, attentionNeeded);
    }
}
