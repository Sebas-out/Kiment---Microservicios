package com.kiments.billing.company;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.UUID;

public final class CompanyDtos {

    private CompanyDtos() {}

    public record CreateCompanyRequest(
            @NotBlank(message = "El RUC es obligatorio")
            @Pattern(regexp = "^\\d{11}$", message = "El RUC debe tener exactamente 11 dígitos numéricos")
            String ruc,

            @NotBlank(message = "La razón social oficial es obligatoria")
            @Size(max = 200, message = "La razón social no puede exceder 200 caracteres")
            String businessName,

            @Size(max = 180, message = "El nombre legal no puede exceder 180 caracteres")
            String legalName,

            @NotBlank(message = "El nombre comercial es obligatorio")
            @Size(max = 120, message = "El nombre comercial no puede exceder 120 caracteres")
            String tradeName,

            @NotBlank(message = "El correo oficial es obligatorio")
            @Email(message = "El formato de correo es inválido")
            @Size(max = 254)
            String email,

            @NotBlank(message = "El teléfono es obligatorio")
            @Pattern(regexp = "^[+\\d ()-]{7,20}$", message = "Teléfono inválido (7 a 20 caracteres)")
            String phone,

            @NotBlank(message = "La dirección fiscal es obligatoria")
            @Size(max = 350, message = "La dirección fiscal no puede exceder 350 caracteres")
            String address,

            @NotBlank(message = "El departamento es obligatorio")
            @Size(max = 60)
            String department,

            @NotBlank(message = "La provincia es obligatoria")
            @Size(max = 60)
            String province,

            @NotBlank(message = "El distrito es obligatorio")
            @Size(max = 60)
            String district,

            @NotBlank(message = "El ubigeo es obligatorio")
            @Pattern(regexp = "^\\d{6}$", message = "El ubigeo debe tener exactamente 6 dígitos")
            String ubigeo,

            @NotBlank(message = "El código de establecimiento SUNAT es obligatorio")
            @Pattern(regexp = "^\\d{4}$", message = "El código de establecimiento SUNAT debe tener 4 dígitos")
            String establishment,

            Boolean electronicEnabled
    ) {}

    public record UpdateCompanyRequest(
            @Pattern(regexp = "^\\d{11}$", message = "El RUC debe tener exactamente 11 dígitos numéricos")
            String ruc,

            @Size(min = 1, max = 200)
            String businessName,

            @Size(max = 180)
            String legalName,

            @Size(min = 1, max = 120)
            String tradeName,

            @Email
            @Size(max = 254)
            String email,

            @Pattern(regexp = "^[+\\d ()-]{7,20}$", message = "Teléfono inválido (7 a 20 caracteres)")
            String phone,

            @Size(min = 1, max = 350)
            String address,

            @Size(min = 1, max = 60)
            String department,

            @Size(min = 1, max = 60)
            String province,

            @Size(min = 1, max = 60)
            String district,

            @Pattern(regexp = "^\\d{6}$", message = "El ubigeo debe tener exactamente 6 dígitos")
            String ubigeo,

            @Pattern(regexp = "^\\d{4}$", message = "El código de establecimiento SUNAT debe tener 4 dígitos")
            String establishment,

            Boolean electronicEnabled,
            Boolean removeLogo,
            Long expectedVersion
    ) {}

    public record CompanyResponse(
            UUID id,
            String ruc,
            String businessName,
            String legalName,
            String tradeName,
            String email,
            String phone,
            String address,
            String department,
            String province,
            String district,
            String ubigeo,
            String establishment,
            boolean electronicEnabled,
            boolean hasLogo,
            String logoContentType,
            String logoChecksumSha256,
            Instant createdAt,
            Instant updatedAt,
            long version
    ) {}

    public record UpsertBranchFiscalSettingRequest(
            @NotBlank(message = "El código de establecimiento SUNAT es obligatorio")
            @Pattern(regexp = "^\\d{4}$", message = "El código de establecimiento SUNAT debe tener exactamente 4 dígitos")
            String sunatEstablishmentCode,

            @Size(max = 350)
            String fiscalAddress,

            @Pattern(regexp = "^$|^\\d{6}$", message = "El ubigeo debe tener exactamente 6 dígitos")
            String ubigeo,

            @NotNull(message = "Debe indicar si la sucursal está habilitada para facturar")
            Boolean billingEnabled
    ) {}

    public record BranchFiscalSettingResponse(
            UUID id,
            UUID branchId,
            UUID companyId,
            String companyRuc,
            String companyBusinessName,
            String sunatEstablishmentCode,
            String effectiveFiscalAddress,
            String effectiveUbigeo,
            boolean billingEnabled,
            Instant createdAt,
            Instant updatedAt,
            long version
    ) {}
}
