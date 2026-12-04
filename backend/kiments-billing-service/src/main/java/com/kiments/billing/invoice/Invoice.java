package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.company.Company;
import com.kiments.billing.series.FiscalSeries;
import com.kiments.billing.sunat.config.BoletaDispatchMode;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatEnvironment;
import jakarta.persistence.*;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "invoices", schema = "billing",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_invoice_correlative",
                columnNames = {"company_id", "environment", "sunat_doc_type_code", "series_code", "correlative_number"}))
public class Invoice {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "sale_id", nullable = false)
    private UUID saleId;

    @Column(name = "origin_sale_doc_number", length = 50)
    private String originSaleDocNumber;

    @Column(name = "branch_id", nullable = false)
    private UUID branchId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(name = "issuer_ruc", nullable = false, length = 11)
    private String issuerRuc;

    @Column(name = "issuer_business_name", nullable = false, length = 200)
    private String issuerBusinessName;

    @Column(name = "issuer_trade_name", nullable = false, length = 120)
    private String issuerTradeName;

    @Column(name = "issuer_establishment_code", nullable = false, length = 4)
    private String issuerEstablishmentCode;

    @Column(name = "issuer_address", nullable = false, length = 350)
    private String issuerAddress;

    @Column(name = "issuer_ubigeo", nullable = false, length = 6)
    private String issuerUbigeo;

    @Enumerated(EnumType.STRING)
    @Column(name = "environment", nullable = false, length = 20)
    private SunatEnvironment environment;

    @Enumerated(EnumType.STRING)
    @Column(name = "integration_mode", nullable = false, length = 20)
    private IntegrationMode integrationMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "dispatch_mode", nullable = false, length = 20)
    private BoletaDispatchMode dispatchMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 20)
    private InvoiceType documentType;

    @Column(name = "sunat_doc_type_code", nullable = false, length = 2)
    private String sunatDocTypeCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "series_id", nullable = false)
    private FiscalSeries series;

    @Column(name = "series_code", nullable = false, length = 4)
    private String seriesCode;

    @Column(name = "correlative_number", nullable = false)
    private long correlativeNumber;

    @Column(name = "full_document_number", nullable = false, length = 16)
    private String fullDocumentNumber;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "issue_time", nullable = false)
    private LocalTime issueTime;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "operation_type_code", nullable = false, length = 4)
    private String operationTypeCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_condition", nullable = false, length = 20)
    private PaymentCondition paymentCondition;

    @Column(name = "credit_pending_amount", precision = 12, scale = 2)
    private BigDecimal creditPendingAmount;

    @Column(name = "customer_doc_type_code", nullable = false, length = 2)
    private String customerDocTypeCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "customer_doc_type", nullable = false, length = 30)
    private CustomerDocType customerDocType;

    @Column(name = "customer_doc_number", length = 30)
    private String customerDocNumber;

    @Column(name = "customer_name", nullable = false, length = 200)
    private String customerName;

    @Column(name = "customer_address", length = 350)
    private String customerAddress;

    @Column(name = "customer_email", length = 254)
    private String customerEmail;

    @Column(name = "igv_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal igvRate;

    @Column(name = "taxable_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxableAmount;

    @Column(name = "exempt_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal exemptAmount;

    @Column(name = "unaffected_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal unaffectedAmount;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "igv_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal igvAmount;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "amount_in_words", nullable = false, length = 300)
    private String amountInWords;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private InvoiceStatus status;

    @Column(name = "certificate_id")
    private UUID certificateId;

    @Column(name = "xml_digest_value", length = 120)
    private String xmlDigestValue;

    @Column(name = "xml_signature_value", columnDefinition = "TEXT")
    private String xmlSignatureValue;

    @Column(name = "qr_payload", columnDefinition = "TEXT")
    private String qrPayload;

    @Column(name = "xml_storage_key", length = 300)
    private String xmlStorageKey;

    @Column(name = "xml_sha256", length = 64)
    private String xmlSha256;

    @Column(name = "zip_storage_key", length = 300)
    private String zipStorageKey;

    @Column(name = "zip_sha256", length = 64)
    private String zipSha256;

    @Column(name = "cdr_storage_key", length = 300)
    private String cdrStorageKey;

    @Column(name = "cdr_sha256", length = 64)
    private String cdrSha256;

    @Column(name = "sunat_response_code", length = 20)
    private String sunatResponseCode;

    @Column(name = "sunat_description", columnDefinition = "TEXT")
    private String sunatDescription;

    @Column(name = "sunat_notes", columnDefinition = "TEXT")
    private String sunatNotes;

    @Column(name = "sunat_ticket", length = 60)
    private String sunatTicket;

    @Column(name = "summary_id")
    private UUID summaryId;

    @Column(name = "void_id")
    private UUID voidId;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "created_by", nullable = false, length = 100)
    private String createdBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    private List<InvoiceLine> lines = new ArrayList<>();

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("installmentNumber ASC")
    private Set<InvoiceInstallment> installments = new LinkedHashSet<>();

    protected Invoice() {}

    public Invoice(UUID id, UUID saleId, String originSaleDocNumber, UUID branchId, Company company,
                   String issuerRuc, String issuerBusinessName, String issuerTradeName,
                   String issuerEstablishmentCode, String issuerAddress, String issuerUbigeo,
                   SunatEnvironment environment, IntegrationMode integrationMode, BoletaDispatchMode dispatchMode,
                   InvoiceType documentType, FiscalSeries series, long correlativeNumber, String fullDocumentNumber,
                   LocalDate issueDate, LocalTime issueTime, String currencyCode, String operationTypeCode,
                   PaymentCondition paymentCondition, BigDecimal creditPendingAmount,
                   CustomerDocType customerDocType, String customerDocNumber, String customerName,
                   String customerAddress, String customerEmail, BigDecimal igvRate, BigDecimal taxableAmount,
                   BigDecimal exemptAmount, BigDecimal unaffectedAmount, BigDecimal discountAmount,
                   BigDecimal igvAmount, BigDecimal totalAmount, String amountInWords, String createdBy) {
        this.id = id != null ? id : UUID.randomUUID();
        this.saleId = saleId;
        this.originSaleDocNumber = originSaleDocNumber;
        this.branchId = branchId;
        this.company = company;
        this.issuerRuc = issuerRuc;
        this.issuerBusinessName = issuerBusinessName;
        this.issuerTradeName = issuerTradeName;
        this.issuerEstablishmentCode = issuerEstablishmentCode;
        this.issuerAddress = issuerAddress;
        this.issuerUbigeo = issuerUbigeo;
        this.environment = environment;
        this.integrationMode = integrationMode;
        this.dispatchMode = dispatchMode;
        this.documentType = documentType;
        this.sunatDocTypeCode = documentType.getSunatCode();
        this.series = series;
        this.seriesCode = series.getSeriesCode();
        this.correlativeNumber = correlativeNumber;
        this.fullDocumentNumber = fullDocumentNumber;
        this.issueDate = issueDate;
        this.issueTime = issueTime;
        this.currencyCode = currencyCode;
        this.operationTypeCode = operationTypeCode;
        this.paymentCondition = paymentCondition;
        this.creditPendingAmount = creditPendingAmount;
        this.customerDocType = customerDocType;
        this.customerDocTypeCode = customerDocType.getSunatCatalog06Code();
        this.customerDocNumber = customerDocNumber;
        this.customerName = customerName;
        this.customerAddress = customerAddress;
        this.customerEmail = customerEmail;
        this.igvRate = igvRate;
        this.taxableAmount = taxableAmount;
        this.exemptAmount = exemptAmount;
        this.unaffectedAmount = unaffectedAmount;
        this.discountAmount = discountAmount;
        this.igvAmount = igvAmount;
        this.totalAmount = totalAmount;
        this.amountInWords = amountInWords;
        this.status = InvoiceStatus.PENDING;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
        this.createdBy = createdBy;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public void transitionTo(InvoiceStatus target) {
        if (!this.status.canTransitionTo(target)) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_INVOICE_STATE_TRANSITION",
                    "Transición fiscal no permitida de " + this.status + " a " + target);
        }
        this.status = target;
        if (target == InvoiceStatus.ACCEPTED || target == InvoiceStatus.ACCEPTED_WITH_OBSERVATIONS) {
            if (this.acceptedAt == null) {
                this.acceptedAt = Instant.now();
            }
        }
    }

    public UUID getId() { return id; }
    public UUID getSaleId() { return saleId; }
    public String getOriginSaleDocNumber() { return originSaleDocNumber; }
    public UUID getBranchId() { return branchId; }
    public Company getCompany() { return company; }
    public String getIssuerRuc() { return issuerRuc; }
    public String getIssuerBusinessName() { return issuerBusinessName; }
    public String getIssuerTradeName() { return issuerTradeName; }
    public String getIssuerEstablishmentCode() { return issuerEstablishmentCode; }
    public String getIssuerAddress() { return issuerAddress; }
    public String getIssuerUbigeo() { return issuerUbigeo; }
    public SunatEnvironment getEnvironment() { return environment; }
    public IntegrationMode getIntegrationMode() { return integrationMode; }
    public BoletaDispatchMode getDispatchMode() { return dispatchMode; }
    public InvoiceType getDocumentType() { return documentType; }
    public String getSunatDocTypeCode() { return sunatDocTypeCode; }
    public FiscalSeries getSeries() { return series; }
    public String getSeriesCode() { return seriesCode; }
    public long getCorrelativeNumber() { return correlativeNumber; }
    public String getFullDocumentNumber() { return fullDocumentNumber; }
    public LocalDate getIssueDate() { return issueDate; }
    public LocalTime getIssueTime() { return issueTime; }
    public String getCurrencyCode() { return currencyCode; }
    public String getOperationTypeCode() { return operationTypeCode; }
    public PaymentCondition getPaymentCondition() { return paymentCondition; }
    public BigDecimal getCreditPendingAmount() { return creditPendingAmount; }
    public String getCustomerDocTypeCode() { return customerDocTypeCode; }
    public CustomerDocType getCustomerDocType() { return customerDocType; }
    public String getCustomerDocNumber() { return customerDocNumber; }
    public String getCustomerName() { return customerName; }
    public String getCustomerAddress() { return customerAddress; }
    public String getCustomerEmail() { return customerEmail; }
    public BigDecimal getIgvRate() { return igvRate; }
    public BigDecimal getTaxableAmount() { return taxableAmount; }
    public BigDecimal getExemptAmount() { return exemptAmount; }
    public BigDecimal getUnaffectedAmount() { return unaffectedAmount; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public BigDecimal getIgvAmount() { return igvAmount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public String getAmountInWords() { return amountInWords; }
    @Column(name="void_reason",length=200)
    private String voidReason;
    @Enumerated(EnumType.STRING) @Column(name="void_previous_status",length=30)
    private InvoiceStatus voidPreviousStatus;
    public String getVoidReason(){return voidReason;}
    public void prepareFiscalVoid(String reason){voidPreviousStatus=status;voidReason=reason;transitionTo(InvoiceStatus.VOID_PENDING);}
    public void rejectFiscalVoid(){transitionTo(voidPreviousStatus!=null?voidPreviousStatus:InvoiceStatus.ACCEPTED);}
    public InvoiceStatus getStatus() { return status; }
    public UUID getCertificateId() { return certificateId; }
    public void setCertificateId(UUID certificateId) { this.certificateId = certificateId; }
    public String getXmlDigestValue() { return xmlDigestValue; }
    public void setXmlDigestValue(String xmlDigestValue) { this.xmlDigestValue = xmlDigestValue; }
    public String getXmlSignatureValue() { return xmlSignatureValue; }
    public void setXmlSignatureValue(String xmlSignatureValue) { this.xmlSignatureValue = xmlSignatureValue; }
    public String getQrPayload() { return qrPayload; }
    public void setQrPayload(String qrPayload) { this.qrPayload = qrPayload; }
    public String getXmlStorageKey() { return xmlStorageKey; }
    public void setXmlStorageKey(String xmlStorageKey) { this.xmlStorageKey = xmlStorageKey; }
    public String getXmlSha256() { return xmlSha256; }
    public void setXmlSha256(String xmlSha256) { this.xmlSha256 = xmlSha256; }
    public String getZipStorageKey() { return zipStorageKey; }
    public void setZipStorageKey(String zipStorageKey) { this.zipStorageKey = zipStorageKey; }
    public String getZipSha256() { return zipSha256; }
    public void setZipSha256(String zipSha256) { this.zipSha256 = zipSha256; }
    public String getCdrStorageKey() { return cdrStorageKey; }
    public void setCdrStorageKey(String cdrStorageKey) { this.cdrStorageKey = cdrStorageKey; }
    public String getCdrSha256() { return cdrSha256; }
    public void setCdrSha256(String cdrSha256) { this.cdrSha256 = cdrSha256; }
    public String getSunatResponseCode() { return sunatResponseCode; }
    public void setSunatResponseCode(String sunatResponseCode) { this.sunatResponseCode = sunatResponseCode; }
    public String getSunatDescription() { return sunatDescription; }
    public void setSunatDescription(String sunatDescription) { this.sunatDescription = sunatDescription; }
    public String getSunatNotes() { return sunatNotes; }
    public void setSunatNotes(String sunatNotes) { this.sunatNotes = sunatNotes; }
    public String getSunatTicket() { return sunatTicket; }
    public void setSunatTicket(String sunatTicket) { this.sunatTicket = sunatTicket; }
    public UUID getSummaryId() { return summaryId; }
    public void setSummaryId(UUID summaryId) { this.summaryId = summaryId; }
    public UUID getVoidId() { return voidId; }
    public void setVoidId(UUID voidId) { this.voidId = voidId; }
    public Instant getAcceptedAt() { return acceptedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getCreatedBy() { return createdBy; }
    public long getVersion() { return version; }
    public List<InvoiceLine> getLines() { return lines; }
    public Set<InvoiceInstallment> getInstallments() { return installments; }
}
