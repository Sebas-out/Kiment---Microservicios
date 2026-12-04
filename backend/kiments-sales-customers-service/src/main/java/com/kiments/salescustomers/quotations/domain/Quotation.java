package com.kiments.salescustomers.quotations.domain;

import com.kiments.salescustomers.customers.domain.Customer;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "quotations", schema = "sales")
public class Quotation {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "quotation_number", nullable = false, unique = true, length = 50)
    private String quotationNumber;

    @Column(name = "series_code", nullable = false, length = 20)
    private String seriesCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @Column(name = "customer_name_snapshot", nullable = false, length = 180)
    private String customerNameSnapshot;

    @Column(name = "customer_doc_type_snapshot", nullable = false, length = 30)
    private String customerDocTypeSnapshot;

    @Column(name = "customer_doc_num_snapshot", length = 30)
    private String customerDocNumSnapshot;

    @Column(name = "customer_phone_snapshot", length = 30)
    private String customerPhoneSnapshot;

    @Column(name = "customer_email_snapshot", length = 254)
    private String customerEmailSnapshot;

    @Column(name = "customer_address_snapshot", length = 300)
    private String customerAddressSnapshot;

    @Column(name = "branch_id", nullable = false)
    private UUID branchId;

    @Column(name = "branch_name_snapshot", nullable = false, length = 120)
    private String branchNameSnapshot;

    @Column(name = "seller_id", nullable = false)
    private UUID sellerId;

    @Column(name = "seller_name_snapshot", nullable = false, length = 160)
    private String sellerNameSnapshot;

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "total", nullable = false, precision = 12, scale = 2)
    private BigDecimal total;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private QuotationStatus status;

    @Column(name = "observations", length = 1500)
    private String observations;

    @Column(name = "converted_sale_id")
    private UUID convertedSaleId;

    @OneToMany(mappedBy = "quotation", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    private List<QuotationItem> items = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    public Quotation() {}

    public Quotation(UUID id, String quotationNumber, String seriesCode, Customer customer,
                     String customerNameSnapshot, String customerDocTypeSnapshot, String customerDocNumSnapshot,
                     String customerPhoneSnapshot, String customerEmailSnapshot, String customerAddressSnapshot,
                     UUID branchId, String branchNameSnapshot, UUID sellerId, String sellerNameSnapshot,
                     BigDecimal subtotal, BigDecimal discountAmount, BigDecimal total, String observations) {
        this.id = id != null ? id : UUID.randomUUID();
        this.quotationNumber = quotationNumber;
        this.seriesCode = seriesCode;
        this.customer = customer;
        this.customerNameSnapshot = customerNameSnapshot;
        this.customerDocTypeSnapshot = customerDocTypeSnapshot;
        this.customerDocNumSnapshot = customerDocNumSnapshot;
        this.customerPhoneSnapshot = customerPhoneSnapshot;
        this.customerEmailSnapshot = customerEmailSnapshot;
        this.customerAddressSnapshot = customerAddressSnapshot;
        this.branchId = branchId;
        this.branchNameSnapshot = branchNameSnapshot;
        this.sellerId = sellerId;
        this.sellerNameSnapshot = sellerNameSnapshot;
        this.subtotal = subtotal;
        this.discountAmount = discountAmount != null ? discountAmount : BigDecimal.ZERO;
        this.total = total;
        this.status = QuotationStatus.ACTIVE;
        this.observations = observations;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getQuotationNumber() {
        return quotationNumber;
    }

    public String getSeriesCode() {
        return seriesCode;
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

    public String getCustomerPhoneSnapshot() {
        return customerPhoneSnapshot;
    }

    public String getCustomerEmailSnapshot() {
        return customerEmailSnapshot;
    }

    public String getCustomerAddressSnapshot() {
        return customerAddressSnapshot;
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

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public QuotationStatus getStatus() {
        return status;
    }

    public void setStatus(QuotationStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }

    public String getObservations() {
        return observations;
    }

    public void setObservations(String observations) {
        this.observations = observations;
        this.updatedAt = Instant.now();
    }

    public void assignCustomer(Customer customer) {
        this.customer = customer;
        this.customerNameSnapshot = customer.getName();
        this.customerDocTypeSnapshot = customer.getDocumentType().name();
        this.customerDocNumSnapshot = customer.getDocumentNumber();
        this.customerPhoneSnapshot = customer.getPhone();
        this.customerEmailSnapshot = customer.getEmail();
        this.customerAddressSnapshot = customer.getAddress();
        this.updatedAt = Instant.now();
    }

    public void assignBranch(UUID branchId, String branchNameSnapshot) {
        this.branchId = branchId;
        this.branchNameSnapshot = branchNameSnapshot;
        this.updatedAt = Instant.now();
    }

    public void updateTotals(BigDecimal subtotal, BigDecimal discountAmount, BigDecimal total) {
        this.subtotal = subtotal;
        this.discountAmount = discountAmount;
        this.total = total;
        this.updatedAt = Instant.now();
    }

    public void touchUpdatedAt() {
        this.updatedAt = Instant.now();
    }

    public UUID getConvertedSaleId() {
        return convertedSaleId;
    }

    public void setConvertedSaleId(UUID convertedSaleId) {
        this.convertedSaleId = convertedSaleId;
        this.updatedAt = Instant.now();
    }

    public List<QuotationItem> getItems() {
        return items;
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
