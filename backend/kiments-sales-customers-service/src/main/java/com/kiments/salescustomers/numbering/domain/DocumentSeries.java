package com.kiments.salescustomers.numbering.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "document_series", schema = "sales",
       uniqueConstraints = @UniqueConstraint(name = "uq_series_type_code", columnNames = {"document_type", "series_code"}))
public class DocumentSeries {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 30)
    private SeriesDocumentType documentType;

    @Column(name = "series_code", nullable = false, length = 20)
    private String seriesCode;

    @Column(name = "last_number", nullable = false)
    private long lastNumber = 0;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    public DocumentSeries() {}

    public DocumentSeries(UUID id, SeriesDocumentType documentType, String seriesCode, long lastNumber, boolean enabled) {
        this.id = id != null ? id : UUID.randomUUID();
        this.documentType = documentType;
        this.seriesCode = seriesCode != null ? seriesCode.trim().toUpperCase() : null;
        this.lastNumber = lastNumber;
        this.enabled = enabled;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public SeriesDocumentType getDocumentType() {
        return documentType;
    }

    public void setDocumentType(SeriesDocumentType documentType) {
        this.documentType = documentType;
        this.updatedAt = Instant.now();
    }

    public String getSeriesCode() {
        return seriesCode;
    }

    public void setSeriesCode(String seriesCode) {
        this.seriesCode = seriesCode != null ? seriesCode.trim().toUpperCase() : null;
        this.updatedAt = Instant.now();
    }

    public long getLastNumber() {
        return lastNumber;
    }

    public void setLastNumber(long lastNumber) {
        this.lastNumber = lastNumber;
        this.updatedAt = Instant.now();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        this.updatedAt = Instant.now();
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
