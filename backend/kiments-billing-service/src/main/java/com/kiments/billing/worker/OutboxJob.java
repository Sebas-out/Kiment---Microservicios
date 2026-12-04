package com.kiments.billing.worker;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox_jobs", schema = "billing")
public class OutboxJob {

    public enum Status {
        PENDING,
        LOCKED,
        COMPLETED,
        FAILED_PERMANENT, PAUSED_ATTENTION
    }

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "job_type", nullable = false, length = 40)
    private String jobType;

    @Column(name = "aggregate_type", nullable = false, length = 40)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false)
    private UUID aggregateId;

    @Column(name = "payload_json", columnDefinition = "TEXT")
    private String payloadJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 25)
    private Status status;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts;

    @Column(name = "next_run_at", nullable = false)
    private Instant nextRunAt;

    @Column(name = "locked_by", length = 100)
    private String lockedBy;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    private Instant deadlineAt;
    private String alertLevel = "NONE";
    public Instant getDeadlineAt(){return deadlineAt;}
    public String getAlertLevel(){return alertLevel;}
    public void deadline(Instant at,String level){deadlineAt=at;alertLevel=level;if(!"NONE".equals(level))requiresAttention=true;}
    private String recoveryPhase = "INITIAL";
    private boolean requiresAttention;
    private Instant lastAttemptAt;
    public String getRecoveryPhase() { return recoveryPhase; }
    public boolean isRequiresAttention() { return requiresAttention; }
    public void recovery(String phase, boolean attention, Instant now) { recoveryPhase=phase; requiresAttention=attention; lastAttemptAt=now; }
    protected OutboxJob() {}

    public OutboxJob(UUID id, String jobType, String aggregateType, UUID aggregateId,
                     String payloadJson, int maxAttempts, Instant nextRunAt) {
        this.id = id != null ? id : UUID.randomUUID();
        this.jobType = jobType;
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateId;
        this.payloadJson = payloadJson;
        this.status = Status.PENDING;
        this.attempts = 0;
        this.maxAttempts = maxAttempts;
        this.nextRunAt = nextRunAt != null ? nextRunAt : Instant.now();
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getJobType() { return jobType; }
    public String getAggregateType() { return aggregateType; }
    public UUID getAggregateId() { return aggregateId; }
    public String getPayloadJson() { return payloadJson; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public int getMaxAttempts() { return maxAttempts; }
    public Instant getNextRunAt() { return nextRunAt; }
    public void setNextRunAt(Instant nextRunAt) { this.nextRunAt = nextRunAt; }
    public String getLockedBy() { return lockedBy; }
    public void setLockedBy(String lockedBy) { this.lockedBy = lockedBy; }
    public Instant getLockedUntil() { return lockedUntil; }
    public void setLockedUntil(Instant lockedUntil) { this.lockedUntil = lockedUntil; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
