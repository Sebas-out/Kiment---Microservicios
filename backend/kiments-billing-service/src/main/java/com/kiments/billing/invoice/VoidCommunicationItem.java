package com.kiments.billing.invoice;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "void_communication_items", schema = "billing")
public class VoidCommunicationItem {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "void_id", nullable = false)
    private VoidCommunication voidCommunication;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(name = "reason", nullable = false, length = 200)
    private String reason;

    protected VoidCommunicationItem() {}

    public VoidCommunicationItem(UUID id, VoidCommunication voidCommunication, Invoice invoice,
                                 int lineNumber, String reason) {
        this.id = id != null ? id : UUID.randomUUID();
        this.voidCommunication = voidCommunication;
        this.invoice = invoice;
        this.lineNumber = lineNumber;
        this.reason = reason;
    }

    public UUID getId() { return id; }
    public VoidCommunication getVoidCommunication() { return voidCommunication; }
    public Invoice getInvoice() { return invoice; }
    public int getLineNumber() { return lineNumber; }
    public String getReason() { return reason; }
}
