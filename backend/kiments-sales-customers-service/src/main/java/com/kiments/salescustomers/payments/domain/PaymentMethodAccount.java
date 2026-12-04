package com.kiments.salescustomers.payments.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_method_accounts", schema = "sales")
public class PaymentMethodAccount {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_method_id", nullable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "label", nullable = false, length = 100)
    private String label;

    @Column(name = "account_number", nullable = false, length = 100)
    private String accountNumber;

    @Column(name = "holder", length = 150)
    private String holder;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    public PaymentMethodAccount() {}

    public PaymentMethodAccount(UUID id, PaymentMethod paymentMethod, String label, String accountNumber, String holder, boolean enabled) {
        this.id = id != null ? id : UUID.randomUUID();
        this.paymentMethod = paymentMethod;
        this.label = label != null ? label.trim() : null;
        this.accountNumber = accountNumber != null ? accountNumber.trim() : null;
        this.holder = holder != null ? holder.trim() : null;
        this.enabled = enabled;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(PaymentMethod paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label != null ? label.trim() : this.label;
        this.updatedAt = Instant.now();
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public void setAccountNumber(String accountNumber) {
        this.accountNumber = accountNumber != null ? accountNumber.trim() : this.accountNumber;
        this.updatedAt = Instant.now();
    }

    public String getHolder() {
        return holder;
    }

    public void setHolder(String holder) {
        this.holder = holder != null ? holder.trim() : null;
        this.updatedAt = Instant.now();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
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
