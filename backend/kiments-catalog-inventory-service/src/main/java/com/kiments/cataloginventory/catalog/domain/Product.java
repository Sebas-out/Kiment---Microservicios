package com.kiments.cataloginventory.catalog.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "products", schema = "catalog_inventory")
@EntityListeners(ProductAuditListener.class)
public class Product {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 1000)
    private String description;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "auto_sku", nullable = false)
    private boolean autoSku = false;

    @Column(name = "auto_barcode", nullable = false)
    private boolean autoBarcode = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "created_by", nullable = false, updatable = false, length = 100)
    private String createdBy;

    @Column(name = "updated_by", nullable = false, length = 100)
    private String updatedBy;

    @Version
    @Column(nullable = false)
    private Long version = 0L;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProductVariant> variants = new ArrayList<>();

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProductImage> images = new ArrayList<>();

    protected Product() {}

    public Product(UUID id, Category category, String name, String description, boolean autoSku, boolean autoBarcode, boolean enabled) {
        this.id = id;
        this.category = category;
        this.name = name != null ? name.trim() : null;
        this.description = description != null ? description.trim() : null;
        this.autoSku = autoSku;
        this.autoBarcode = autoBarcode;
        this.enabled = enabled;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void update(Category category, String name, String description) {
        if (category != null) this.category = category;
        if (name != null) this.name = name.trim();
        if (description != null) this.description = description.trim();
        markModified();
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        markModified();
    }

    public void addVariant(ProductVariant variant) {
        variants.add(variant);
        variant.setProduct(this);
    }

    public void addImage(ProductImage image) {
        images.add(image);
        image.setProduct(this);
    }

    /** Actor comes from the authenticated backend context, never from an input DTO. */
    public void recordCreation(UUID actor) {
        if (createdBy == null && actor != null) {
            createdBy = actor.toString();
            updatedBy = createdBy;
        }
    }

    void initializeAudit() {
        if (createdAt == null) createdAt = Instant.now();
        if (updatedAt == null) updatedAt = createdAt;
        if (createdBy == null) createdBy = ProductAuditListener.actor();
        if (updatedBy == null || "SYSTEM".equals(updatedBy)) updatedBy = createdBy;
    }

    public void markModified() {
        updatedAt = Instant.now();
        updatedBy = ProductAuditListener.actor();
    }

    public String getCreatedBy() { return createdBy; }
    public String getUpdatedBy() { return updatedBy; }

    public UUID getId() { return id; }
    public Category getCategory() { return category; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public boolean isEnabled() { return enabled; }
    public boolean isAutoSku() { return autoSku; }
    public boolean isAutoBarcode() { return autoBarcode; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
    public List<ProductVariant> getVariants() { return variants; }
    public List<ProductImage> getImages() { return images; }
}
