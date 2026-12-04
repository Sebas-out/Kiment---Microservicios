package com.kiments.billing.series;

import com.kiments.billing.company.Company;
import com.kiments.billing.sunat.config.SunatEnvironment;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "fiscal_series", schema = "billing",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_fiscal_series",
                columnNames = {"company_id", "environment", "document_type", "series_code"}))
public class FiscalSeries {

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
    @Column(name = "document_type", nullable = false, length = 20)
    private FiscalDocumentType documentType;

    @Column(name = "series_code", nullable = false, length = 4)
    private String seriesCode;

    @Column(name = "last_number", nullable = false)
    private long lastNumber;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected FiscalSeries() {}

    public FiscalSeries(UUID id, Company company, SunatEnvironment environment, FiscalDocumentType documentType,
                        String seriesCode, long lastNumber, boolean isDefault, boolean enabled) {
        this.id = id != null ? id : UUID.randomUUID();
        this.company = company;
        this.environment = environment;
        this.documentType = documentType;
        this.seriesCode = seriesCode;
        this.lastNumber = lastNumber;
        this.isDefault = isDefault;
        this.enabled = enabled;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public Company getCompany() { return company; }
    public SunatEnvironment getEnvironment() { return environment; }
    public FiscalDocumentType getDocumentType() { return documentType; }
    public void setDocumentType(FiscalDocumentType documentType) { this.documentType = documentType; }
    public String getSeriesCode() { return seriesCode; }
    public void setSeriesCode(String seriesCode) { this.seriesCode = seriesCode; }
    public long getLastNumber() { return lastNumber; }
    public void setLastNumber(long lastNumber) { this.lastNumber = lastNumber; }
    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean aDefault) { isDefault = aDefault; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }
}
