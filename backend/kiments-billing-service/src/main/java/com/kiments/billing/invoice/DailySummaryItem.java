package com.kiments.billing.invoice;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "daily_summary_items", schema = "billing")
public class DailySummaryItem {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "summary_id", nullable = false)
    private DailySummary summary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(name = "status_code", nullable = false, length = 2)
    private String statusCode;

    protected DailySummaryItem() {}

    public DailySummaryItem(UUID id, DailySummary summary, Invoice invoice, int lineNumber, String statusCode) {
        this.id = id != null ? id : UUID.randomUUID();
        this.summary = summary;
        this.invoice = invoice;
        this.lineNumber = lineNumber;
        this.statusCode = statusCode;
    }

    public UUID getId() { return id; }
    public DailySummary getSummary() { return summary; }
    public Invoice getInvoice() { return invoice; }
    public int getLineNumber() { return lineNumber; }
    public String getStatusCode() { return statusCode; }
}
