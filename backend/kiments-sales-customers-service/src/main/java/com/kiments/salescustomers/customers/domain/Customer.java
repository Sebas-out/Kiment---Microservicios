package com.kiments.salescustomers.customers.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "customers", schema = "sales")
public class Customer {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = 180)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 30)
    private DocumentType documentType;

    @Column(name = "document_number", length = 30)
    private String documentNumber;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "phone_normalized", length = 30)
    private String phoneNormalized;

    @Column(name = "email", length = 254)
    private String email;

    @Column(name = "address", length = 300)
    private String address;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "is_generic", nullable = false)
    private boolean generic = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    public Customer() {}

    public Customer(UUID id, String name, DocumentType documentType, String documentNumber, String phone, String email, String address, boolean enabled, boolean generic, String createdBy) {
        this.id = id != null ? id : UUID.randomUUID();
        this.name = name != null ? name.trim() : null;
        this.documentType = documentType != null ? documentType : DocumentType.SIN_DOCUMENTO;
        this.documentNumber = CustomerNormalizer.normalizeDocumentNumber(this.documentType, documentNumber);
        this.phone = CustomerNormalizer.cleanOptionalText(phone);
        this.phoneNormalized = CustomerNormalizer.normalizePhone(phone);
        this.email = CustomerNormalizer.cleanOptionalText(email);
        this.address = CustomerNormalizer.cleanOptionalText(address);
        this.enabled = enabled;
        this.generic = generic;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
        this.createdBy = createdBy;
        this.updatedBy = createdBy;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
        this.updatedAt = Instant.now();
    }

    public DocumentType getDocumentType() {
        return documentType;
    }

    public void setDocumentType(DocumentType documentType) {
        this.documentType = documentType != null ? documentType : DocumentType.SIN_DOCUMENTO;
        if (this.documentType == DocumentType.SIN_DOCUMENTO) {
            this.documentNumber = null;
        }
        this.updatedAt = Instant.now();
    }

    public String getDocumentNumber() {
        return documentNumber;
    }

    public void setDocumentNumber(String documentNumber) {
        this.documentNumber = CustomerNormalizer.normalizeDocumentNumber(this.documentType, documentNumber);
        this.updatedAt = Instant.now();
    }

    public String getPhone() {
        return phone;
    }

    public String getPhoneNormalized() {
        return phoneNormalized;
    }

    public void setPhone(String phone) {
        this.phone = CustomerNormalizer.cleanOptionalText(phone);
        this.phoneNormalized = CustomerNormalizer.normalizePhone(phone);
        this.updatedAt = Instant.now();
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email != null && !email.isBlank() ? email.trim() : null;
        this.updatedAt = Instant.now();
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address != null && !address.isBlank() ? address.trim() : null;
        this.updatedAt = Instant.now();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        this.updatedAt = Instant.now();
    }

    public boolean isGeneric() {
        return generic;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
        this.updatedAt = Instant.now();
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public Long getVersion() {
        return version;
    }
}
