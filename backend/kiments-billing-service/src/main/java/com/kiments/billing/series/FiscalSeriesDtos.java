package com.kiments.billing.series;

import com.kiments.billing.sunat.config.SunatEnvironment;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class FiscalSeriesDtos {

    private FiscalSeriesDtos() {}

    public record CreateFiscalSeriesRequest(
            @NotBlank(message = "El tipo de comprobante es obligatorio")
            String documentType,

            SunatEnvironment environment,

            @NotBlank(message = "El código de serie es obligatorio")
            @Size(min = 4, max = 4, message = "La serie fiscal SUNAT debe tener exactamente 4 caracteres")
            String seriesCode,

            @Min(value = 0, message = "El correlativo inicial no puede ser negativo")
            @Max(value = 99999998, message = "El correlativo inicial excede el máximo SUNAT (99999998)")
            Long initialNumber,

            Boolean isDefault,
            Boolean enabled
    ) {}

    public record UpdateFiscalSeriesRequest(
            @Size(min = 4, max = 4, message = "La serie fiscal SUNAT debe tener exactamente 4 caracteres")
            String seriesCode,

            @Min(value = 0, message = "El correlativo no puede ser negativo")
            @Max(value = 99999998, message = "El correlativo excede el máximo SUNAT (99999998)")
            Long lastNumber,

            Boolean isDefault,
            Boolean enabled,
            Long expectedVersion
    ) {}

    public record ChangeSeriesStatusRequest(
            @NotNull(message = "El estado enabled es obligatorio")
            Boolean enabled
    ) {}

    public record FiscalSeriesResponse(
            UUID id,
            UUID companyId,
            SunatEnvironment environment,
            FiscalDocumentType documentType,
            String sunatDocTypeCode,
            String seriesCode,
            long lastNumber,
            long nextNumber,
            boolean isDefault,
            boolean enabled,
            boolean used,
            String ownerService,
            List<String> editableFields,
            Instant createdAt,
            Instant updatedAt,
            long version
    ) {}
}
