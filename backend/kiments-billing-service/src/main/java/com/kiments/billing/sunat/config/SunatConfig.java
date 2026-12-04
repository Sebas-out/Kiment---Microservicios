package com.kiments.billing.sunat.config;

import com.kiments.billing.company.Company;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sunat_configs", schema = "billing")
public class SunatConfig {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false, unique = true)
    private Company company;

    @Enumerated(EnumType.STRING)
    @Column(name = "environment", nullable = false, length = 20)
    private SunatEnvironment environment = SunatEnvironment.BETA;

    @Enumerated(EnumType.STRING)
    @Column(name = "integration_mode", nullable = false, length = 20)
    private IntegrationMode integrationMode = IntegrationMode.SIMULADO;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "sol_user", length = 60)
    private String solUser;

    @Column(name = "sol_password_encrypted", columnDefinition = "TEXT")
    private String solPasswordEncrypted;

    @Column(name = "igv_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal igvRate = new BigDecimal("18.00");

    @Enumerated(EnumType.STRING)
    @Column(name = "boleta_dispatch_mode", nullable = false, length = 20)
    private BoletaDispatchMode boletaDispatchMode = BoletaDispatchMode.INDIVIDUAL;

    @Column(name = "bill_url", length = 500)
    private String billUrl;

    @Column(name = "consult_url", length = 500)
    private String consultUrl;

    @Column(name = "client_id", length = 180)
    private String clientId;

    @Column(name = "client_secret_encrypted", columnDefinition = "TEXT")
    private String clientSecretEncrypted;

    @Column(name = "token_url", length = 500)
    private String tokenUrl;

    @Column(name = "cpe_url", length = 500)
    private String cpeUrl;

    @Column(name = "production_activated_at")
    private Instant productionActivatedAt;

    @Column(name = "production_activated_by", length = 100)
    private String productionActivatedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by", nullable = false, length = 100)
    private String updatedBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected SunatConfig() {}

    public SunatConfig(UUID id, Company company, String actorId) {
        this.id = id != null ? id : UUID.randomUUID();
        this.company = company;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
        this.updatedBy = actorId;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public Company getCompany() { return company; }
    public SunatEnvironment getEnvironment() { return environment; }
    public void setEnvironment(SunatEnvironment environment) { this.environment = environment; }
    public IntegrationMode getIntegrationMode() { return integrationMode; }
    public void setIntegrationMode(IntegrationMode integrationMode) { this.integrationMode = integrationMode; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getSolUser() { return solUser; }
    public void setSolUser(String solUser) { this.solUser = solUser; }
    public String getSolPasswordEncrypted() { return solPasswordEncrypted; }
    public void setSolPasswordEncrypted(String solPasswordEncrypted) { this.solPasswordEncrypted = solPasswordEncrypted; }
    public BigDecimal getIgvRate() { return igvRate; }
    public void setIgvRate(BigDecimal igvRate) { this.igvRate = igvRate; }
    public BoletaDispatchMode getBoletaDispatchMode() { return boletaDispatchMode; }
    public void setBoletaDispatchMode(BoletaDispatchMode boletaDispatchMode) { this.boletaDispatchMode = boletaDispatchMode; }
    public String getBillUrl() { return billUrl; }
    public void setBillUrl(String billUrl) { this.billUrl = billUrl; }
    public String getConsultUrl() { return consultUrl; }
    public void setConsultUrl(String consultUrl) { this.consultUrl = consultUrl; }
    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }
    public String getClientSecretEncrypted() { return clientSecretEncrypted; }
    public void setClientSecretEncrypted(String clientSecretEncrypted) { this.clientSecretEncrypted = clientSecretEncrypted; }
    public String getTokenUrl() { return tokenUrl; }
    public void setTokenUrl(String tokenUrl) { this.tokenUrl = tokenUrl; }
    public String getCpeUrl() { return cpeUrl; }
    public void setCpeUrl(String cpeUrl) { this.cpeUrl = cpeUrl; }
    public Instant getProductionActivatedAt() { return productionActivatedAt; }
    public void setProductionActivatedAt(Instant productionActivatedAt) { this.productionActivatedAt = productionActivatedAt; }
    public String getProductionActivatedBy() { return productionActivatedBy; }
    public void setProductionActivatedBy(String productionActivatedBy) { this.productionActivatedBy = productionActivatedBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public long getVersion() { return version; }
}
