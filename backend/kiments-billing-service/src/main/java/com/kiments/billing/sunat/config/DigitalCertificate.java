package com.kiments.billing.sunat.config;

import com.kiments.billing.company.Company;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "digital_certificates", schema = "billing")
public class DigitalCertificate {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(name = "alias", nullable = false, length = 120)
    private String alias;

    @Column(name = "original_filename", nullable = false, length = 200)
    private String originalFilename;

    @Column(name = "storage_key", nullable = false, length = 300)
    private String storageKey;

    @Column(name = "certificate_password_encrypted", nullable = false, columnDefinition = "TEXT")
    private String certificatePasswordEncrypted;

    @Column(name = "sha256_checksum", nullable = false, length = 64)
    private String sha256Checksum;

    @Column(name = "serial_number", nullable = false, length = 120)
    private String serialNumber;

    @Column(name = "subject_dn", nullable = false, length = 500)
    private String subjectDn;

    @Column(name = "issuer_dn", nullable = false, length = 500)
    private String issuerDn;

    @Column(name = "valid_from", nullable = false)
    private Instant validFrom;

    @Column(name = "valid_until", nullable = false)
    private Instant validUntil;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "uploaded_at", nullable = false, updatable = false)
    private Instant uploadedAt;

    @Column(name = "uploaded_by", nullable = false, length = 100)
    private String uploadedBy;

    protected DigitalCertificate() {}

    public DigitalCertificate(UUID id, Company company, String alias, String originalFilename,
                              String storageKey, String certificatePasswordEncrypted, String sha256Checksum,
                              String serialNumber, String subjectDn, String issuerDn,
                              Instant validFrom, Instant validUntil, boolean active, String uploadedBy) {
        this.id = id != null ? id : UUID.randomUUID();
        this.company = company;
        this.alias = alias;
        this.originalFilename = originalFilename;
        this.storageKey = storageKey;
        this.certificatePasswordEncrypted = certificatePasswordEncrypted;
        this.sha256Checksum = sha256Checksum;
        this.serialNumber = serialNumber;
        this.subjectDn = subjectDn;
        this.issuerDn = issuerDn;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
        this.active = active;
        this.uploadedAt = Instant.now();
        this.uploadedBy = uploadedBy;
    }

    public UUID getId() { return id; }
    public Company getCompany() { return company; }
    public String getAlias() { return alias; }
    public String getOriginalFilename() { return originalFilename; }
    public String getStorageKey() { return storageKey; }
    public String getCertificatePasswordEncrypted() { return certificatePasswordEncrypted; }
    public String getSha256Checksum() { return sha256Checksum; }
    public String getSerialNumber() { return serialNumber; }
    public String getSubjectDn() { return subjectDn; }
    public String getIssuerDn() { return issuerDn; }
    public Instant getValidFrom() { return validFrom; }
    public Instant getValidUntil() { return validUntil; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getUploadedAt() { return uploadedAt; }
    public String getUploadedBy() { return uploadedBy; }
}
