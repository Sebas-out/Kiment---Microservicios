package com.kiments.billing.company;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "branch_fiscal_settings", schema = "billing")
public class BranchFiscalSetting {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "branch_id", nullable = false, unique = true)
    private UUID branchId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(name = "sunat_establishment_code", nullable = false, length = 4)
    private String sunatEstablishmentCode;

    @Column(name = "fiscal_address", length = 350)
    private String fiscalAddress;

    @Column(name = "ubigeo", length = 6)
    private String ubigeo;

    @Column(name = "billing_enabled", nullable = false)
    private boolean billingEnabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by", nullable = false, length = 100)
    private String updatedBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected BranchFiscalSetting() {}

    public BranchFiscalSetting(UUID id, UUID branchId, Company company, String sunatEstablishmentCode,
                               String fiscalAddress, String ubigeo, boolean billingEnabled, String actorId) {
        this.id = id != null ? id : UUID.randomUUID();
        this.branchId = branchId;
        this.company = company;
        this.sunatEstablishmentCode = sunatEstablishmentCode;
        this.fiscalAddress = fiscalAddress;
        this.ubigeo = ubigeo;
        this.billingEnabled = billingEnabled;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
        this.updatedBy = actorId;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getBranchId() { return branchId; }
    public Company getCompany() { return company; }
    public void setCompany(Company company) { this.company = company; }
    public String getSunatEstablishmentCode() { return sunatEstablishmentCode; }
    public void setSunatEstablishmentCode(String sunatEstablishmentCode) { this.sunatEstablishmentCode = sunatEstablishmentCode; }
    public String getFiscalAddress() { return fiscalAddress; }
    public void setFiscalAddress(String fiscalAddress) { this.fiscalAddress = fiscalAddress; }
    public String getUbigeo() { return ubigeo; }
    public void setUbigeo(String ubigeo) { this.ubigeo = ubigeo; }
    public boolean isBillingEnabled() { return billingEnabled; }
    public void setBillingEnabled(boolean billingEnabled) { this.billingEnabled = billingEnabled; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public long getVersion() { return version; }
}
