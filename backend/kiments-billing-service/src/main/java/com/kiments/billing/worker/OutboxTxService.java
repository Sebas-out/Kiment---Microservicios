package com.kiments.billing.worker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Servicio transaccional dedicado para operaciones de claiming y estado sobre outbox_jobs,
 * evitando self-invocation sobre @Transactional dentro de OutboxWorker.
 */
@Service
public class OutboxTxService {

    private static final Logger log = LoggerFactory.getLogger(OutboxTxService.class);

    @org.springframework.beans.factory.annotation.Autowired private FiscalDeadlineService deadlines;
    @org.springframework.beans.factory.annotation.Autowired private com.kiments.billing.invoice.InvoiceRepository invoices;
    private final OutboxJobRepository outboxRepository;
    @org.springframework.beans.factory.annotation.Autowired private RecoveryPolicyCalculator recoveryPolicy;
    @org.springframework.beans.factory.annotation.Autowired private java.time.Clock clock;

    public OutboxTxService(OutboxJobRepository outboxRepository) {
        this.outboxRepository = outboxRepository;
    }

    @Transactional
    public List<UUID> claimBatch(String workerId, int batchSize, long lockDurationSeconds) {
        Instant now = Instant.now();
        int released = outboxRepository.releaseExpiredLocks(now);
        if (released > 0) {
            log.warn("Worker {} liberó {} lock(s) vencido(s) de outbox", workerId, released);
        }

        long lockSec = lockDurationSeconds > 0 ? lockDurationSeconds : 120L;
        List<OutboxJob> due = outboxRepository.findDueJobsForUpdate(now, PageRequest.of(0, batchSize));
        for (OutboxJob job : due) {
            if("INVOICE".equals(job.getAggregateType()) && !"NOTIFY_MS03_STATUS".equals(job.getJobType())) {
                invoices.findById(job.getAggregateId()).ifPresent(inv->{
                    var evaluation=deadlines.evaluate(deadlines.computeInvoiceDeadline(inv));
                    job.deadline(evaluation.deadlineAt(),evaluation.alertLevel().name());
                    if(evaluation.expired() && inv.getStatus()!=com.kiments.billing.invoice.InvoiceStatus.UNKNOWN){
                        job.setStatus(OutboxJob.Status.PAUSED_ATTENTION);
                        job.setLastError("Plazo de envío vencido: requiere revisión administrativa, sin renumerar ni cambiar fecha");
                    }
                });
            }
            if(job.getStatus()==OutboxJob.Status.PAUSED_ATTENTION) continue;
            job.setStatus(OutboxJob.Status.LOCKED);
            job.setLockedBy(workerId);
            job.setLockedUntil(now.plusSeconds(lockSec));
        }
        outboxRepository.saveAllAndFlush(due);
        return due.stream().filter(j->j.getStatus()==OutboxJob.Status.LOCKED).map(OutboxJob::getId).toList();
    }

    @Transactional
    public void markCompleted(UUID jobId) {
        outboxRepository.findById(jobId).ifPresent(job -> {
            job.setStatus(OutboxJob.Status.COMPLETED);
            job.setLockedBy(null);
            job.setLockedUntil(null);
            outboxRepository.save(job);
        });
    }

    @Transactional
    public void markFailedPermanent(UUID jobId, String error) {
        outboxRepository.findById(jobId).ifPresent(job -> {
            job.setAttempts(job.getAttempts() + 1);
            job.setLastError(truncate(error));
            job.setLockedBy(null);
            job.setLockedUntil(null);
            job.setStatus(OutboxJob.Status.FAILED_PERMANENT);
            outboxRepository.save(job);
        });
    }

    @Transactional
    public void reschedule(UUID jobId, String error) {
        outboxRepository.findById(jobId).ifPresent(job -> {
            int nextAttempt = job.getAttempts() + 1;
            job.setAttempts(nextAttempt);
            job.setLastError(truncate(error));
            job.setLockedBy(null);
            job.setLockedUntil(null);

            var decision = recoveryPolicy.computeNextSchedule(nextAttempt, 0, job.getCreatedAt(), null,
                    error != null && error.startsWith("RECONCILE_ONLY"));
            job.recovery(decision.phase().name(), decision.requiresAttention(), clock.instant());
            job.setNextRunAt(decision.nextRunAt());
            job.setStatus(decision.exceededMaxRecoveryWindow() ? OutboxJob.Status.PAUSED_ATTENTION : OutboxJob.Status.PENDING);
            outboxRepository.save(job);
        });
    }

    @Transactional
    public void reactivate(UUID jobId) {
        var job=outboxRepository.lockById(jobId).orElseThrow(()->new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND));
        if(job.getStatus()!=OutboxJob.Status.PAUSED_ATTENTION) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"Solo trabajos pausados");
        job.recovery("RECONCILE_ONLY",true,clock.instant());
        job.setNextRunAt(clock.instant());job.setStatus(OutboxJob.Status.PENDING);
        job.setLastError("Reactivación administrativa: conserva documentos y numeración");
    }

    @Transactional public void pauseForConfiguration(UUID id) {
        outboxRepository.lockById(id).ifPresent(job->{
            job.setStatus(OutboxJob.Status.PAUSED_ATTENTION);job.setLockedBy(null);job.setLockedUntil(null);
            job.recovery("PAUSED_CONFIG",true,clock.instant());job.setLastError("Configuración SUNAT requiere revisión administrativa");
        });
    }

    private String truncate(String error) {
        if (error == null) {
            return null;
        }
        return error.length() > 1000 ? error.substring(0, 1000) : error;
    }
}
