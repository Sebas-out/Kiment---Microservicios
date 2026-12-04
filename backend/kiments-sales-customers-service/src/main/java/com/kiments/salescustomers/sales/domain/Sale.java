package com.kiments.salescustomers.sales.domain;

import com.kiments.salescustomers.customers.domain.Customer;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "sales", schema = "sales")
public class Sale {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "order_number", nullable = false, unique = true, length = 50)
    private String orderNumber;

    @Column(name = "order_sequence", nullable = false, unique = true, updatable = false)
    private Long orderSequence;

    @Column(name = "series_code", length = 20)
    private String seriesCode;

    @Column(name = "document_number", length = 50)
    private String documentNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 30)
    private SaleDocumentType documentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "commercial_status", nullable = false, length = 30)
    private CommercialStatus commercialStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "internal_document_status", nullable = false, length = 30)
    private InternalDocumentStatus internalDocumentStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "fiscal_status", nullable = false, length = 30)
    private FiscalStatus fiscalStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "inventory_status", nullable = false, length = 30)
    private InventoryStatus inventoryStatus;

    @Column(name = "branch_id", nullable = false)
    private UUID branchId;

    @Column(name = "branch_name_snapshot", nullable = false, length = 120)
    private String branchNameSnapshot;

    @Column(name = "seller_id", nullable = false)
    private UUID sellerId;

    @Column(name = "seller_name_snapshot", nullable = false, length = 160)
    private String sellerNameSnapshot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @Column(name = "customer_name_snapshot", nullable = false, length = 180)
    private String customerNameSnapshot;

    @Column(name = "customer_doc_type_snapshot", nullable = false, length = 30)
    private String customerDocTypeSnapshot;

    @Column(name = "customer_doc_num_snapshot", length = 30)
    private String customerDocNumSnapshot;

    @Column(name = "customer_address_snapshot", length = 300)
    private String customerAddressSnapshot;

    @Column(name = "customer_phone_snapshot", length = 30)
    private String customerPhoneSnapshot;

    @Column(name = "customer_email_snapshot", length = 254)
    private String customerEmailSnapshot;

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    @Enumerated(EnumType.STRING)
    @Column(name = "discount_type", nullable = false, length = 20)
    private DiscountType discountType;

    @Column(name = "discount_value", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountValue;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "total", nullable = false, precision = 12, scale = 2)
    private BigDecimal total;

    @Column(name = "observations", length = 1000)
    private String observations;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by", length = 100)
    private String cancelledBy;

    @Column(name = "quotation_id")
    private UUID quotationId;

    @OneToMany(mappedBy = "sale", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    private List<SaleItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "sale", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SalePayment> payments = new ArrayList<>();

    @OneToMany(mappedBy = "sale", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC")
    private List<SaleOperation> operations = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    public Sale() {}

    public Sale(UUID id, String orderNumber, SaleDocumentType documentType, UUID branchId, String branchNameSnapshot,
                UUID sellerId, String sellerNameSnapshot, Customer customer,
                String customerNameSnapshot, String customerDocTypeSnapshot, String customerDocNumSnapshot,
                String customerAddressSnapshot, String customerPhoneSnapshot, String customerEmailSnapshot,
                BigDecimal subtotal, DiscountType discountType, BigDecimal discountValue, BigDecimal discountAmount,
                BigDecimal total, String observations, UUID quotationId) {
        this(id, orderNumber, null, documentType, branchId, branchNameSnapshot,
                sellerId, sellerNameSnapshot, customer,
                customerNameSnapshot, customerDocTypeSnapshot, customerDocNumSnapshot,
                customerAddressSnapshot, customerPhoneSnapshot, customerEmailSnapshot,
                subtotal, discountType, discountValue, discountAmount,
                total, observations, quotationId);
    }

    public Sale(UUID id, String orderNumber, Long orderSequence, SaleDocumentType documentType, UUID branchId, String branchNameSnapshot,
                UUID sellerId, String sellerNameSnapshot, Customer customer,
                String customerNameSnapshot, String customerDocTypeSnapshot, String customerDocNumSnapshot,
                String customerAddressSnapshot, String customerPhoneSnapshot, String customerEmailSnapshot,
                BigDecimal subtotal, DiscountType discountType, BigDecimal discountValue, BigDecimal discountAmount,
                BigDecimal total, String observations, UUID quotationId) {
        this.id = id != null ? id : UUID.randomUUID();
        this.orderNumber = orderNumber;
        this.orderSequence = orderSequence;
        this.documentType = documentType;
        this.commercialStatus = CommercialStatus.DRAFT;
        this.internalDocumentStatus = InternalDocumentStatus.NONE;
        this.fiscalStatus = FiscalStatus.NOT_APPLICABLE;
        this.inventoryStatus = InventoryStatus.PENDING;
        this.branchId = branchId;
        this.branchNameSnapshot = branchNameSnapshot;
        this.sellerId = sellerId;
        this.sellerNameSnapshot = sellerNameSnapshot;
        this.customer = customer;
        this.customerNameSnapshot = customerNameSnapshot;
        this.customerDocTypeSnapshot = customerDocTypeSnapshot;
        this.customerDocNumSnapshot = customerDocNumSnapshot;
        this.customerAddressSnapshot = customerAddressSnapshot;
        this.customerPhoneSnapshot = customerPhoneSnapshot;
        this.customerEmailSnapshot = customerEmailSnapshot;
        this.subtotal = subtotal;
        this.discountType = discountType != null ? discountType : DiscountType.NONE;
        this.discountValue = discountValue != null ? discountValue : BigDecimal.ZERO;
        this.discountAmount = discountAmount != null ? discountAmount : BigDecimal.ZERO;
        this.total = total;
        this.observations = observations;
        this.quotationId = quotationId;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public Long getOrderSequence() {
        return orderSequence;
    }

    public String getSeriesCode() {
        return seriesCode;
    }

    public void setSeriesCode(String seriesCode) {
        this.seriesCode = seriesCode;
        this.updatedAt = Instant.now();
    }

    public String getDocumentNumber() {
        return documentNumber;
    }

    public void setDocumentNumber(String documentNumber) {
        this.documentNumber = documentNumber;
        this.updatedAt = Instant.now();
    }

    public SaleDocumentType getDocumentType() {
        return documentType;
    }

    public CommercialStatus getCommercialStatus() {
        return commercialStatus;
    }

    public void setCommercialStatus(CommercialStatus commercialStatus) {
        this.commercialStatus = commercialStatus;
        this.updatedAt = Instant.now();
    }

    public InternalDocumentStatus getInternalDocumentStatus() {
        return internalDocumentStatus;
    }

    public void setInternalDocumentStatus(InternalDocumentStatus internalDocumentStatus) {
        this.internalDocumentStatus = internalDocumentStatus;
        this.updatedAt = Instant.now();
    }

    public FiscalStatus getFiscalStatus() {
        return fiscalStatus;
    }

    public void setFiscalStatus(FiscalStatus fiscalStatus) {
        this.fiscalStatus = fiscalStatus;
        this.updatedAt = Instant.now();
    }

    public InventoryStatus getInventoryStatus() {
        return inventoryStatus;
    }

    public void setInventoryStatus(InventoryStatus inventoryStatus) {
        this.inventoryStatus = inventoryStatus;
        this.updatedAt = Instant.now();
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getBranchNameSnapshot() {
        return branchNameSnapshot;
    }

    public UUID getSellerId() {
        return sellerId;
    }

    public String getSellerNameSnapshot() {
        return sellerNameSnapshot;
    }

    public Customer getCustomer() {
        return customer;
    }

    public String getCustomerNameSnapshot() {
        return customerNameSnapshot;
    }

    public String getCustomerDocTypeSnapshot() {
        return customerDocTypeSnapshot;
    }

    public String getCustomerDocNumSnapshot() {
        return customerDocNumSnapshot;
    }

    public String getCustomerAddressSnapshot() {
        return customerAddressSnapshot;
    }

    public String getCustomerPhoneSnapshot() {
        return customerPhoneSnapshot;
    }

    public String getCustomerEmailSnapshot() {
        return customerEmailSnapshot;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public DiscountType getDiscountType() {
        return discountType;
    }

    public BigDecimal getDiscountValue() {
        return discountValue;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public String getObservations() {
        return observations;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public void setCancelReason(String cancelReason) {
        this.cancelReason = cancelReason;
        this.updatedAt = Instant.now();
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(Instant cancelledAt) {
        this.cancelledAt = cancelledAt;
        this.updatedAt = Instant.now();
    }

    public String getCancelledBy() {
        return cancelledBy;
    }

    public void setCancelledBy(String cancelledBy) {
        this.cancelledBy = cancelledBy;
        this.updatedAt = Instant.now();
    }

    public UUID getQuotationId() {
        return quotationId;
    }

    public List<SaleItem> getItems() {
        return items;
    }

    public List<SalePayment> getPayments() {
        return payments;
    }

    public List<SaleOperation> getOperations() {
        return operations;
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
