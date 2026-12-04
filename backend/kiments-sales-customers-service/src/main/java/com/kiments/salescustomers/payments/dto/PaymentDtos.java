package com.kiments.salescustomers.payments.dto;

import com.kiments.salescustomers.payments.domain.PaymentMethodKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PaymentDtos {

    private PaymentDtos() {}

    public record CreateMethod(
            @NotBlank(message = "El código identificador es obligatorio")
            @Pattern(regexp = "^[A-Z0-9_-]{2,40}$", message = "El código debe contener entre 2 y 40 caracteres en mayúsculas, números o guiones")
            String code,

            @NotBlank(message = "El nombre del método de pago es obligatorio")
            @Size(max = 100, message = "El nombre no puede exceder 100 caracteres")
            String name,

            @Size(max = 300, message = "La descripción no puede exceder 300 caracteres")
            String description,

            @NotNull(message = "El tipo/categoría de método es obligatorio")
            PaymentMethodKind kind,

            Boolean enabled
    ) {}

    public record UpdateMethod(
            @Size(min = 1, max = 100, message = "El nombre debe tener entre 1 y 100 caracteres")
            String name,

            @Size(max = 300, message = "La descripción no puede exceder 300 caracteres")
            String description,

            PaymentMethodKind kind
    ) {}

    public record ChangeStatus(
            @NotNull(message = "El estado enabled es obligatorio")
            Boolean enabled
    ) {}

    public record MethodResponse(
            UUID id,
            String code,
            String name,
            String description,
            PaymentMethodKind kind,
            boolean enabled,
            List<AccountResponse> accounts,
            Instant createdAt,
            Instant updatedAt,
            Long version
    ) {}

    public record CreateAccount(
            @NotBlank(message = "La etiqueta o nombre del banco/cuenta es obligatoria")
            @Size(max = 100, message = "La etiqueta no puede exceder 100 caracteres")
            String label,

            @NotBlank(message = "El número de cuenta, CCI o referencia es obligatorio")
            @Size(max = 100, message = "El número de cuenta no puede exceder 100 caracteres")
            String accountNumber,

            @Size(max = 150, message = "El titular no puede exceder 150 caracteres")
            String holder,

            Boolean enabled
    ) {}

    public record UpdateAccount(
            @Size(min = 1, max = 100)
            String label,

            @Size(min = 1, max = 100)
            String accountNumber,

            @Size(max = 150)
            String holder,

            Boolean enabled
    ) {}

    public record AccountResponse(
            UUID id,
            UUID paymentMethodId,
            String label,
            String accountNumber,
            String holder,
            boolean enabled
    ) {}

    public record BranchRuleDto(
            @NotNull(message = "El método de pago es obligatorio")
            UUID paymentMethodId,

            boolean enabled,
            boolean requireOperationCode,
            boolean requireOperationDate,
            boolean requireOperationTime
    ) {}

    public record UpdateBranchRulesRequest(
            @NotEmpty(message = "Debe proporcionar la lista de configuraciones de métodos")
            @Valid
            List<BranchRuleDto> rules
    ) {}

    public record BranchRuleResponse(
            UUID id,
            UUID branchId,
            UUID paymentMethodId,
            String paymentMethodCode,
            String paymentMethodName,
            boolean enabled,
            boolean requireOperationCode,
            boolean requireOperationDate,
            boolean requireOperationTime
    ) {}

    public record PosPaymentOptionResponse(
            UUID id,
            String code,
            String name,
            PaymentMethodKind kind,
            boolean enabled,
            boolean requireOperationCode,
            boolean requireOperationDate,
            boolean requireOperationTime,
            List<AccountResponse> accounts
    ) {}
}
