package com.kiments.salescustomers.numbering.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class NumberingDtos {

    private NumberingDtos() {}

    public record CreateSeries(
            @NotBlank(message = "El tipo de documento es obligatorio")
            String documentType,

            @NotBlank(message = "El código de serie es obligatorio")
            @Pattern(regexp = "^[A-Z0-9-]{2,12}$", message = "La serie debe contener entre 2 y 12 caracteres alfanuméricos en mayúsculas o guiones")
            String seriesCode,

            @Min(value = 0, message = "El correlativo inicial no puede ser negativo")
            Long initialNumber,

            Boolean enabled
    ) {}

    public record UpdateSeries(
            @Pattern(regexp = "^[A-Z0-9-]{2,12}$", message = "La serie debe contener entre 2 y 12 caracteres alfanuméricos")
            String seriesCode,

            @Min(value = 0, message = "El correlativo no puede ser negativo")
            Long lastNumber,

            Boolean enabled
    ) {}

    public record ChangeStatus(
            @NotNull(message = "El estado enabled es obligatorio")
            Boolean enabled
    ) {}

    public record SeriesResponse(
            UUID id,
            String documentType,
            String seriesCode,
            long lastNumber,
            long nextNumber,
            boolean enabled,
            boolean used,
            String ownerService,
            List<String> editableFields,
            Instant createdAt,
            Instant updatedAt,
            Long version
    ) {}
}
