package com.kiments.salescustomers.payments.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "branch_payment_method_settings", schema = "sales")
public class BranchPaymentMethodSetting {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "branch_id", nullable = false)
    private UUID branchId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_method_id", nullable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "require_operation_code", nullable = false)
    private boolean requireOperationCode = false;

    @Column(name = "require_operation_date", nullable = false)
    private boolean requireOperationDate = false;

    @Column(name = "require_operation_time", nullable = false)
    private boolean requireOperationTime = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    public BranchPaymentMethodSetting() {}

    public BranchPaymentMethodSetting(UUID id, UUID branchId, PaymentMethod paymentMethod, boolean enabled, boolean requireOperationCode, boolean requireOperationDate, boolean requireOperationTime) {
        this.id = id != null ? id : UUID.randomUUID();
        this.branchId = branchId;
        this.paymentMethod = paymentMethod;
        this.enabled = enabled;
        this.requireOperationCode = requireOperationCode;
        this.requireOperationDate = requireOperationDate;
        this.requireOperationTime = requireOperationTime;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        this.updatedAt = Instant.now();
    }

    public boolean isRequireOperationCode() {
        return requireOperationCode;
    }

    public void setRequireOperationCode(boolean requireOperationCode) {
        this.requireOperationCode = requireOperationCode;
        this.updatedAt = Instant.now();
    }

    public boolean isRequireOperationDate() {
        return requireOperationDate;
    }

    public void setRequireOperationDate(boolean requireOperationDate) {
        this.requireOperationDate = requireOperationDate;
        this.updatedAt = Instant.now();
    }

    public boolean isRequireOperationTime() {
        return requireOperationTime;
    }

    public void setRequireOperationTime(boolean requireOperationTime) {
        this.requireOperationTime = requireOperationTime;
        this.updatedAt = Instant.now();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Long getVersion() {
        return version;
    }
}
