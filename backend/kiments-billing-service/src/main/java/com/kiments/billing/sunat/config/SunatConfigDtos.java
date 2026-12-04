package com.kiments.billing.sunat.config;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SunatConfigDtos {

    private SunatConfigDtos() {}

    public record UpdateSunatConfigRequest(
            SunatEnvironment environment,
            IntegrationMode integrationMode,
            Boolean enabled,

            @Size(max = 60)
            String solUser,

            @Size(max = 150)
            String solPassword,

            Boolean clearSolPassword,

            @DecimalMin(value = "0.00", message = "IGV no puede ser negativo")
            @DecimalMax(value = "100.00", message = "IGV no puede exceder 100%")
            BigDecimal igvRate,

            BoletaDispatchMode boletaDispatchMode,

            @Size(max = 500)
            String billUrl,

            @Size(max = 500)
            String consultUrl,

            @Size(max = 180)
            String clientId,

            @Size(max = 250)
            String clientSecret,

            Boolean clearClientSecret,

            @Size(max = 500)
            String tokenUrl,

            @Size(max = 500)
            String cpeUrl,

            Long expectedVersion
    ) {}

    public record CertificateMetadataResponse(
            UUID id,
            String alias,
            String originalFilename,
            String sha256Checksum,
            String serialNumber,
            String subjectDn,
            String issuerDn,
            Instant validFrom,
            Instant validUntil,
            boolean active,
            Instant uploadedAt,
            String uploadedBy
    ) {}

    public record SunatConfigResponse(
            UUID id,
            UUID companyId,
            SunatEnvironment environment,
            IntegrationMode integrationMode,
            boolean enabled,
            String solUser,
            boolean hasSolPassword,
            BigDecimal igvRate,
            BoletaDispatchMode boletaDispatchMode,
            String effectiveBillUrl,
            String effectiveConsultUrl,
            String billUrl,
            String consultUrl,
            String clientId,
            boolean hasClientSecret,
            String tokenUrl,
            String cpeUrl,
            boolean productionDeploymentAllowed,
            boolean hasActiveCertificate,
            CertificateMetadataResponse activeCertificate,
            List<String> nonApplicableCapabilitiesNote,
            Instant productionActivatedAt,
            String productionActivatedBy,
            Instant createdAt,
            Instant updatedAt,
            long version
    ) {}

    public record SunatConfigTestRequest(
            boolean checkRemoteConnectivity
    ) {}

    public record TestCheckItem(
            String name,
            boolean passed,
            String detail
    ) {}

    public record SunatConfigTestResponse(
            SunatEnvironment environment,
            IntegrationMode integrationMode,
            boolean localValid,
            Boolean remoteConnectivityOk,
            String summary,
            List<TestCheckItem> checks
    ) {}
}
