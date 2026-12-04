package com.kiments.billing.invoice;

import com.kiments.billing.company.Company;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatEnvironment;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "void_communications", schema = "billing")
public class VoidCommunication {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Enumerated(EnumType.STRING)
    @Column(name = "environment", nullable = false, length = 20)
    private SunatEnvironment environment;

    @Enumerated(EnumType.STRING)
    @Column(name = "integration_mode", nullable = false, length = 20)
    private IntegrationMode integrationMode;

    @Column(name = "void_code", nullable = false, length = 30)
    private String voidCode;

    @Column(name = "reference_date", nullable = false)
    private LocalDate referenceDate;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "daily_sequence", nullable = false)
    private int dailySequence;

    @Column(name = "reason", nullable = false, length = 200)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private SummaryStatus status;

    @Column(name = "sunat_ticket", length = 60)
    private String sunatTicket;

    @Column(name = "sunat_response_code", length = 20)
    private String sunatResponseCode;

    @Column(name = "sunat_description", columnDefinition = "TEXT")
    private String sunatDescription;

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

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "created_by", nullable = false, length = 100)
    private String createdBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @OneToMany(mappedBy = "voidCommunication", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    private List<VoidCommunicationItem> items = new ArrayList<>();

    protected VoidCommunication() {}

    public VoidCommunication(UUID id, Company company, SunatEnvironment environment, IntegrationMode integrationMode,
                             String voidCode, LocalDate referenceDate, LocalDate issueDate,
                             int dailySequence, String reason, String createdBy) {
        this.id = id != null ? id : UUID.randomUUID();
        this.company = company;
        this.environment = environment;
        this.integrationMode = integrationMode;
        this.voidCode = voidCode;
        this.referenceDate = referenceDate;
        this.issueDate = issueDate;
        this.dailySequence = dailySequence;
        this.reason = reason;
        this.status = SummaryStatus.PENDING;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
        this.createdBy = createdBy;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public Company getCompany() { return company; }
    public SunatEnvironment getEnvironment() { return environment; }
    public IntegrationMode getIntegrationMode() { return integrationMode; }
    public String getVoidCode() { return voidCode; }
    public LocalDate getReferenceDate() { return referenceDate; }
    public LocalDate getIssueDate() { return issueDate; }
    public int getDailySequence() { return dailySequence; }
    public String getReason() { return reason; }
    public SummaryStatus getStatus() { return status; }
    public void setStatus(SummaryStatus status) { this.status = status; }
    public String getSunatTicket() { return sunatTicket; }
    public void setSunatTicket(String sunatTicket) { this.sunatTicket = sunatTicket; }
    public String getSunatResponseCode() { return sunatResponseCode; }
    public void setSunatResponseCode(String sunatResponseCode) { this.sunatResponseCode = sunatResponseCode; }
    public String getSunatDescription() { return sunatDescription; }
    public void setSunatDescription(String sunatDescription) { this.sunatDescription = sunatDescription; }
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
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getCreatedBy() { return createdBy; }
    public long getVersion() { return version; }
    public List<VoidCommunicationItem> getItems() { return items; }
}
