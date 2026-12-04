package com.kiments.billing.invoice;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "invoice_installments", schema = "billing",
        uniqueConstraints = @UniqueConstraint(name = "uq_invoice_installment", columnNames = {"invoice_id", "installment_number"}))
public class InvoiceInstallment {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    @Column(name = "installment_number", nullable = false)
    private int installmentNumber;

    @Column(name = "code", nullable = false, length = 20)
    private String code;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    protected InvoiceInstallment() {}

    public InvoiceInstallment(UUID id, Invoice invoice, int installmentNumber, BigDecimal amount, LocalDate dueDate) {
        this.id = id != null ? id : UUID.randomUUID();
        this.invoice = invoice;
        this.installmentNumber = installmentNumber;
        this.code = String.format("Cuota%03d", installmentNumber);
        this.amount = amount;
        this.dueDate = dueDate;
    }

    public UUID getId() { return id; }
    public Invoice getInvoice() { return invoice; }
    public int getInstallmentNumber() { return installmentNumber; }
    public String getCode() { return code; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getDueDate() { return dueDate; }
}
