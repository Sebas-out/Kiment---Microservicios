package com.kiments.salescustomers.sales.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "sale_items", schema = "sales",
       uniqueConstraints = @UniqueConstraint(name = "uq_sale_item_line", columnNames = {"sale_id", "line_number"}))
public class SaleItem {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_id", nullable = false)
    private Sale sale;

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

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "price_type", nullable = false, length = 20)
    private PriceType priceType;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "total", nullable = false, precision = 12, scale = 2)
    private BigDecimal total;

    public SaleItem() {}

    public SaleItem(UUID id, Sale sale, int lineNumber, UUID productId, UUID variantId,
                    String productNameSnapshot, String skuSnapshot, String colorNameSnapshot,
                    String sizeNameSnapshot, int quantity, PriceType priceType,
                    BigDecimal unitPrice, BigDecimal subtotal, BigDecimal discountAmount, BigDecimal total) {
        this.id = id != null ? id : UUID.randomUUID();
        this.sale = sale;
        this.lineNumber = lineNumber;
        this.productId = productId;
        this.variantId = variantId;
        this.productNameSnapshot = productNameSnapshot;
        this.skuSnapshot = skuSnapshot;
        this.colorNameSnapshot = colorNameSnapshot;
        this.sizeNameSnapshot = sizeNameSnapshot;
        this.quantity = quantity;
        this.priceType = priceType;
        this.unitPrice = unitPrice;
        this.subtotal = subtotal;
        this.discountAmount = discountAmount;
        this.total = total;
    }

    public UUID getId() {
        return id;
    }

    public Sale getSale() {
        return sale;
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

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public BigDecimal getTotal() {
        return total;
    }
}
