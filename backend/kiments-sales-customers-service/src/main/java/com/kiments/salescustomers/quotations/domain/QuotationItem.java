package com.kiments.salescustomers.quotations.domain;

import com.kiments.salescustomers.sales.domain.PriceType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "quotation_items", schema = "sales",
       uniqueConstraints = @UniqueConstraint(name = "uq_quotation_item_line", columnNames = {"quotation_id", "line_number"}))
public class QuotationItem {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "quotation_id", nullable = false)
    private Quotation quotation;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "product_name_snapshot", nullable = false, length = 180)
    private String productNameSnapshot;

    @Column(name = "sku_snapshot", nullable = false, length = 60)
    private String skuSnapshot;

    @Column(name = "color_name_snapshot", nullable = false, length = 60)
    private String colorNameSnapshot;

    @Column(name = "size_name_snapshot", nullable = false, length = 60)
    private String sizeNameSnapshot;

    @Column(name = "image_url_snapshot", length = 500)
    private String imageUrlSnapshot;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "price_type", nullable = false, length = 20)
    private PriceType priceType;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    public QuotationItem() {}

    public QuotationItem(UUID id, Quotation quotation, int lineNumber, UUID productId, UUID variantId,
                         String productNameSnapshot, String skuSnapshot, String colorNameSnapshot,
                         String sizeNameSnapshot, String imageUrlSnapshot, int quantity,
                         PriceType priceType, BigDecimal unitPrice, BigDecimal subtotal) {
        this.id = id != null ? id : UUID.randomUUID();
        this.quotation = quotation;
        this.lineNumber = lineNumber;
        this.productId = productId;
        this.variantId = variantId;
        this.productNameSnapshot = productNameSnapshot;
        this.skuSnapshot = skuSnapshot;
        this.colorNameSnapshot = colorNameSnapshot;
        this.sizeNameSnapshot = sizeNameSnapshot;
        this.imageUrlSnapshot = imageUrlSnapshot;
        this.quantity = quantity;
        this.priceType = priceType;
        this.unitPrice = unitPrice;
        this.subtotal = subtotal;
    }

    public UUID getId() {
        return id;
    }

    public Quotation getQuotation() {
        return quotation;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public UUID getProductId() {
        return productId;
    }

    public UUID getVariantId() {
        return variantId;
    }

    public String getProductNameSnapshot() {
        return productNameSnapshot;
    }

    public String getSkuSnapshot() {
        return skuSnapshot;
    }

    public String getColorNameSnapshot() {
        return colorNameSnapshot;
    }

    public String getSizeNameSnapshot() {
        return sizeNameSnapshot;
    }

    public String getImageUrlSnapshot() {
        return imageUrlSnapshot;
    }

    public int getQuantity() {
        return quantity;
    }

    public PriceType getPriceType() {
        return priceType;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }
}
