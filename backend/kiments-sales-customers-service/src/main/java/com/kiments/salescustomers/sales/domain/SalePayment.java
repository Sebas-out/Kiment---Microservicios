package com.kiments.salescustomers.sales.domain;

import com.kiments.salescustomers.payments.domain.PaymentMethod;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "sale_payments", schema = "sales")
public class SalePayment {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_id", nullable = false)
    private Sale sale;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_method_id", nullable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "payment_method_code_snapshot", nullable = false, length = 40)
    private String paymentMethodCodeSnapshot;

    @Column(name = "payment_method_name_snapshot", nullable = false, length = 100)
    private String paymentMethodNameSnapshot;

    @Column(name = "payment_method_kind_snapshot", nullable = false, length = 30)
    private String paymentMethodKindSnapshot;

    @Column(name = "account_reference_snapshot", length = 120)
    private String accountReferenceSnapshot;

    @Column(name = "amount_applied", nullable = false, precision = 12, scale = 2)
    private BigDecimal amountApplied;

    @Column(name = "cash_received", precision = 12, scale = 2)
    private BigDecimal cashReceived;

    @Column(name = "change_given", precision = 12, scale = 2)
    private BigDecimal changeGiven;

    @Column(name = "operation_code", length = 100)
    private String operationCode;

    @Column(name = "operation_date")
    private LocalDate operationDate;

    @Column(name = "operation_time")
    private LocalTime operationTime;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    public SalePayment() {}

    public SalePayment(UUID id, Sale sale, PaymentMethod paymentMethod, String paymentMethodCodeSnapshot,
                       String paymentMethodNameSnapshot, String paymentMethodKindSnapshot,
                       String accountReferenceSnapshot, BigDecimal amountApplied, BigDecimal cashReceived,
                       BigDecimal changeGiven, String operationCode, LocalDate operationDate, LocalTime operationTime) {
        this.id = id != null ? id : UUID.randomUUID();
        this.sale = sale;
        this.paymentMethod = paymentMethod;
        this.paymentMethodCodeSnapshot = paymentMethodCodeSnapshot;
        this.paymentMethodNameSnapshot = paymentMethodNameSnapshot;
        this.paymentMethodKindSnapshot = paymentMethodKindSnapshot;
        this.accountReferenceSnapshot = accountReferenceSnapshot;
        this.amountApplied = amountApplied;
        this.cashReceived = cashReceived;
        this.changeGiven = changeGiven;
        this.operationCode = operationCode;
        this.operationDate = operationDate;
        this.operationTime = operationTime;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public Sale getSale() {
        return sale;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(PaymentMethod paymentMethod) {
        this.paymentMethod = paymentMethod;
        if (paymentMethod != null) {
            this.paymentMethodCodeSnapshot = paymentMethod.getCode();
            this.paymentMethodNameSnapshot = paymentMethod.getName();
            this.paymentMethodKindSnapshot = paymentMethod.getKind().name();
        }
    }

    public String getPaymentMethodCodeSnapshot() {
        return paymentMethodCodeSnapshot;
    }

    public String getPaymentMethodNameSnapshot() {
        return paymentMethodNameSnapshot;
    }

    public String getPaymentMethodKindSnapshot() {
        return paymentMethodKindSnapshot;
    }

    public String getAccountReferenceSnapshot() {
        return accountReferenceSnapshot;
    }

    public BigDecimal getAmountApplied() {
        return amountApplied;
    }

    public void setAmountApplied(BigDecimal amountApplied) {
        this.amountApplied = amountApplied;
    }

    public BigDecimal getCashReceived() {
        return cashReceived;
    }

    public BigDecimal getChangeGiven() {
        return changeGiven;
    }

    public String getOperationCode() {
        return operationCode;
    }

    public void setOperationCode(String operationCode) {
        this.operationCode = operationCode;
    }

    public LocalDate getOperationDate() {
        return operationDate;
    }

    public LocalTime getOperationTime() {
        return operationTime;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Long getVersion() {
        return version;
    }
}
