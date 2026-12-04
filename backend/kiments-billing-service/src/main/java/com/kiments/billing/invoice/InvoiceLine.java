package com.kiments.billing.invoice;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "invoice_lines", schema = "billing",
        uniqueConstraints = @UniqueConstraint(name = "uq_invoice_line_num", columnNames = {"invoice_id", "line_number"}))
public class InvoiceLine {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "variant_id")
    private UUID variantId;

    @Column(name = "sku", nullable = false, length = 60)
    private String sku;

    @Column(name = "description", nullable = false, length = 300)
    private String description;

    @Column(name = "unit_code", nullable = false, length = 10)
    private String unitCode;

    @Column(name = "quantity", nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    @Column(name = "tax_affection_code", nullable = false, length = 2)
    private String taxAffectionCode;

    @Column(name = "unit_price_incl_igv", nullable = false, precision = 12, scale = 4)
    private BigDecimal unitPriceInclIgv;

    @Column(name = "unit_value_excl_igv", nullable = false, precision = 12, scale = 6)
    private BigDecimal unitValueExclIgv;

    @Column(name = "line_extension_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineExtensionAmount;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "igv_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal igvAmount;

    @Column(name = "line_total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineTotalAmount;

    protected InvoiceLine() {}

    public InvoiceLine(UUID id, Invoice invoice, int lineNumber, UUID productId, UUID variantId,
                       String sku, String description, String unitCode, BigDecimal quantity,
                       String taxAffectionCode, BigDecimal unitPriceInclIgv, BigDecimal unitValueExclIgv,
                       BigDecimal lineExtensionAmount, BigDecimal discountAmount,
                       BigDecimal igvAmount, BigDecimal lineTotalAmount) {
        this.id = id != null ? id : UUID.randomUUID();
        this.invoice = invoice;
        this.lineNumber = lineNumber;
        this.productId = productId;
        this.variantId = variantId;
        this.sku = sku;
        this.description = description;
        this.unitCode = unitCode;
        this.quantity = quantity;
        this.taxAffectionCode = taxAffectionCode;
        this.unitPriceInclIgv = unitPriceInclIgv;
        this.unitValueExclIgv = unitValueExclIgv;
        this.lineExtensionAmount = lineExtensionAmount;
        this.discountAmount = discountAmount;
        this.igvAmount = igvAmount;
        this.lineTotalAmount = lineTotalAmount;
    }

    public UUID getId() { return id; }
    public Invoice getInvoice() { return invoice; }
    public int getLineNumber() { return lineNumber; }
    public UUID getProductId() { return productId; }
    public UUID getVariantId() { return variantId; }
    public String getSku() { return sku; }
    public String getDescription() { return description; }
    public String getUnitCode() { return unitCode; }
    public BigDecimal getQuantity() { return quantity; }
    public String getTaxAffectionCode() { return taxAffectionCode; }
    public BigDecimal getUnitPriceInclIgv() { return unitPriceInclIgv; }
    public BigDecimal getUnitValueExclIgv() { return unitValueExclIgv; }
    public BigDecimal getLineExtensionAmount() { return lineExtensionAmount; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public BigDecimal getIgvAmount() { return igvAmount; }
    public BigDecimal getLineTotalAmount() { return lineTotalAmount; }
}
