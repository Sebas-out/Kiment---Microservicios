package com.kiments.billing.company;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "companies", schema = "billing")
public class Company {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "singleton_key", nullable = false, unique = true, length = 20)
    private String singletonKey = "PRIMARY";

    @Column(name = "ruc", nullable = false, unique = true, length = 11)
    private String ruc;

    @Column(name = "business_name", nullable = false, length = 200)
    private String businessName;

    @Column(name = "legal_name", length = 180)
    private String legalName;

    @Column(name = "trade_name", nullable = false, length = 120)
    private String tradeName;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "phone", nullable = false, length = 20)
    private String phone;

    @Column(name = "fiscal_address", nullable = false, length = 350)
    private String fiscalAddress;

    @Column(name = "department", nullable = false, length = 60)
    private String department;

    @Column(name = "province", nullable = false, length = 60)
    private String province;

    @Column(name = "district", nullable = false, length = 60)
    private String district;

    @Column(name = "ubigeo", nullable = false, length = 6)
    private String ubigeo;

    @Column(name = "establishment_code", nullable = false, length = 4)
    private String establishmentCode;

    @Column(name = "electronic_enabled", nullable = false)
    private boolean electronicEnabled;

    @Column(name = "logo_storage_key", length = 300)
    private String logoStorageKey;

    @Column(name = "logo_content_type", length = 50)
    private String logoContentType;

    @Column(name = "logo_checksum_sha256", length = 64)
    private String logoChecksumSha256;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "created_by", nullable = false, length = 100)
    private String createdBy;

    @Column(name = "updated_by", nullable = false, length = 100)
    private String updatedBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Company() {}

    public Company(UUID id, String ruc, String businessName, String legalName, String tradeName,
                   String email, String phone, String fiscalAddress, String department,
                   String province, String district, String ubigeo, String establishmentCode,
                   boolean electronicEnabled, String actorId) {
        this.id = id != null ? id : UUID.randomUUID();
        this.singletonKey = "PRIMARY";
        this.ruc = ruc;
        this.businessName = businessName;
        this.legalName = legalName;
        this.tradeName = tradeName;
        this.email = email;
        this.phone = phone;
        this.fiscalAddress = fiscalAddress;
        this.department = department;
        this.province = province;
        this.district = district;
        this.ubigeo = ubigeo;
        this.establishmentCode = establishmentCode;
        this.electronicEnabled = electronicEnabled;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getSingletonKey() { return singletonKey; }
    public String getRuc() { return ruc; }
    public void setRuc(String ruc) { this.ruc = ruc; }
    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }
    public String getLegalName() { return legalName; }
    public void setLegalName(String legalName) { this.legalName = legalName; }
    public String getTradeName() { return tradeName; }
    public void setTradeName(String tradeName) { this.tradeName = tradeName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getFiscalAddress() { return fiscalAddress; }
    public void setFiscalAddress(String fiscalAddress) { this.fiscalAddress = fiscalAddress; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getProvince() { return province; }
    public void setProvince(String province) { this.province = province; }
    public String getDistrict() { return district; }
    public void setDistrict(String district) { this.district = district; }
    public String getUbigeo() { return ubigeo; }
    public void setUbigeo(String ubigeo) { this.ubigeo = ubigeo; }
    public String getEstablishmentCode() { return establishmentCode; }
    public void setEstablishmentCode(String establishmentCode) { this.establishmentCode = establishmentCode; }
    public boolean isElectronicEnabled() { return electronicEnabled; }
    public void setElectronicEnabled(boolean electronicEnabled) { this.electronicEnabled = electronicEnabled; }
    public String getLogoStorageKey() { return logoStorageKey; }
    public void setLogoStorageKey(String logoStorageKey) { this.logoStorageKey = logoStorageKey; }
    public String getLogoContentType() { return logoContentType; }
    public void setLogoContentType(String logoContentType) { this.logoContentType = logoContentType; }
    public String getLogoChecksumSha256() { return logoChecksumSha256; }
    public void setLogoChecksumSha256(String logoChecksumSha256) { this.logoChecksumSha256 = logoChecksumSha256; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getCreatedBy() { return createdBy; }
    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public long getVersion() { return version; }
}
