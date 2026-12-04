package com.kiments.salescustomers.sales.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sale_payment_corrections", schema = "sales")
public class SalePaymentCorrection {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_id", nullable = false)
    private Sale sale;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_payment_id", nullable = false)
    private SalePayment salePayment;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "old_payment_method_code", nullable = false, length = 40)
    private String oldPaymentMethodCode;

    @Column(name = "new_payment_method_code", nullable = false, length = 40)
    private String newPaymentMethodCode;

    @Column(name = "old_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal oldAmount;

    @Column(name = "new_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal newAmount;

    @Column(name = "old_operation_code", length = 100)
    private String oldOperationCode;

    @Column(name = "new_operation_code", length = 100)
    private String newOperationCode;

    @Column(name = "authorized_by", nullable = false, length = 100)
    private String authorizedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public SalePaymentCorrection() {}

    public SalePaymentCorrection(UUID id, Sale sale, SalePayment salePayment, String reason,
                                 String oldPaymentMethodCode, String newPaymentMethodCode,
                                 BigDecimal oldAmount, BigDecimal newAmount,
                                 String oldOperationCode, String newOperationCode,
                                 String authorizedBy) {
        this.id = id != null ? id : UUID.randomUUID();
        this.sale = sale;
        this.salePayment = salePayment;
        this.reason = reason;
        this.oldPaymentMethodCode = oldPaymentMethodCode;
        this.newPaymentMethodCode = newPaymentMethodCode;
        this.oldAmount = oldAmount;
        this.newAmount = newAmount;
        this.oldOperationCode = oldOperationCode;
        this.newOperationCode = newOperationCode;
        this.authorizedBy = authorizedBy;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public Sale getSale() {
        return sale;
    }

    public SalePayment getSalePayment() {
        return salePayment;
    }

    public String getReason() {
        return reason;
    }

    public String getOldPaymentMethodCode() {
        return oldPaymentMethodCode;
    }

    public String getNewPaymentMethodCode() {
        return newPaymentMethodCode;
    }

    public BigDecimal getOldAmount() {
        return oldAmount;
    }

    public BigDecimal getNewAmount() {
        return newAmount;
    }

    public String getOldOperationCode() {
        return oldOperationCode;
    }

    public String getNewOperationCode() {
        return newOperationCode;
    }

    public String getAuthorizedBy() {
        return authorizedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
