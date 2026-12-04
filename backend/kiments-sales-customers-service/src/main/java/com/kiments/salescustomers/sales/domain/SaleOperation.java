package com.kiments.salescustomers.sales.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sale_operations", schema = "sales")
public class SaleOperation {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_id", nullable = false)
    private Sale sale;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation_type", nullable = false, length = 40)
    private SaleOperationType operationType;

    @Column(name = "target_service", nullable = false, length = 40)
    private String targetService;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private SaleOperationStatus status;

    @Column(name = "request_payload", columnDefinition = "TEXT")
    private String requestPayload;

    @Column(name = "response_payload", columnDefinition = "TEXT")
    private String responsePayload;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "retry_count", nullable = false)
    private int retryCount = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public SaleOperation() {}

    public SaleOperation(UUID id, Sale sale, SaleOperationType operationType, String targetService,
                         String idempotencyKey, SaleOperationStatus status, String requestPayload) {
        this.id = id != null ? id : UUID.randomUUID();
        this.sale = sale;
        this.operationType = operationType;
        this.targetService = targetService;
        this.idempotencyKey = idempotencyKey;
        this.status = status;
        this.requestPayload = requestPayload;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public Sale getSale() {
        return sale;
    }

    public SaleOperationType getOperationType() {
        return operationType;
    }

    public String getTargetService() {
        return targetService;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public SaleOperationStatus getStatus() {
        return status;
    }

    public void setStatus(SaleOperationStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }

    public String getRequestPayload() {
        return requestPayload;
    }

    public String getResponsePayload() {
        return responsePayload;
    }

    public void setResponsePayload(String responsePayload) {
        this.responsePayload = responsePayload;
        this.updatedAt = Instant.now();
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
        this.updatedAt = Instant.now();
    }

    public int getRetryCount() {
        return retryCount;
    }

    public void incrementRetry() {
        this.retryCount++;
        this.updatedAt = Instant.now();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
