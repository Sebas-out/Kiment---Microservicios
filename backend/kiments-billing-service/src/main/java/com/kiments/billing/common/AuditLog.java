package com.kiments.billing.common;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_logs", schema = "billing")
public class AuditLog {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "entity_name", nullable = false, length = 60)
    private String entityName;

    @Column(name = "entity_id", nullable = false)
    private UUID entityId;

    @Column(name = "action", nullable = false, length = 50)
    private String action;

    @Column(name = "actor_id", nullable = false, length = 100)
    private String actorId;

    @Column(name = "correlation_id", length = 100)
    private String correlationId;

    @Column(name = "details", columnDefinition = "TEXT")
    private String details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditLog() {}

    public AuditLog(UUID id, String entityName, UUID entityId, String action,
                    String actorId, String correlationId, String details) {
        this.id = id != null ? id : UUID.randomUUID();
        this.entityName = entityName;
        this.entityId = entityId;
        this.action = action;
        this.actorId = actorId;
        this.correlationId = correlationId;
        this.details = details;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getEntityName() { return entityName; }
    public UUID getEntityId() { return entityId; }
    public String getAction() { return action; }
    public String getActorId() { return actorId; }
    public String getCorrelationId() { return correlationId; }
    public String getDetails() { return details; }
    public Instant getCreatedAt() { return createdAt; }
}
