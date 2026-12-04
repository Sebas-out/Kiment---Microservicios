package com.kiments.salescustomers.customers.dto;

import com.kiments.salescustomers.customers.domain.DocumentType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class CustomerDtos {

    private CustomerDtos() {}

    public record Create(
            @NotBlank(message = "El nombre del cliente es obligatorio")
            @Size(max = 180, message = "El nombre no puede exceder 180 caracteres")
            String name,

            @NotNull(message = "El tipo de documento es obligatorio")
            DocumentType documentType,

            @Size(max = 30, message = "El número de documento no puede exceder 30 caracteres")
            String documentNumber,

            @Pattern(regexp = "^$|^\\+?[0-9 ()-]{7,20}$", message = "El teléfono no tiene un formato válido")
            String phone,

            @Email(message = "El correo electrónico no es válido")
            @Size(max = 254, message = "El correo electrónico no puede exceder 254 caracteres")
            String email,

            @Size(max = 300, message = "La dirección no puede exceder 300 caracteres")
            String address,

            Boolean enabled
    ) {
        public Create {
            name = name != null ? name.trim() : null;
            documentNumber = documentNumber != null ? documentNumber.trim() : null;
            phone = phone != null ? phone.trim() : null;
            email = email != null ? email.trim() : null;
            address = address != null ? address.trim() : null;
        }
    }

    public record QuickCreate(
            @NotBlank(message = "El nombre o alias del cliente es obligatorio")
            @Size(max = 180, message = "El nombre no puede exceder 180 caracteres")
            String name,

            @NotBlank(message = "El número de teléfono/celular es obligatorio para registro rápido")
            @Pattern(regexp = "^\\+?[0-9 ()-]{7,20}$", message = "El teléfono celular no tiene un formato válido")
            String phone,

            @Email(message = "El correo electrónico no es válido")
            @Size(max = 254, message = "El correo no puede exceder 254 caracteres")
            String email,

            @Size(max = 300, message = "La dirección no puede exceder 300 caracteres")
            String address
    ) {
        public QuickCreate {
            name = name != null ? name.trim() : null;
            phone = phone != null ? phone.trim() : null;
            email = email != null ? email.trim() : null;
            address = address != null ? address.trim() : null;
        }
    }

    public record Update(
            @Size(min = 1, max = 180, message = "El nombre debe tener entre 1 y 180 caracteres")
            String name,

            DocumentType documentType,

            @Size(max = 30, message = "El documento no puede exceder 30 caracteres")
            String documentNumber,

            @Pattern(regexp = "^$|^\\+?[0-9 ()-]{7,20}$", message = "El teléfono no tiene un formato válido")
            String phone,

            @Email(message = "El correo electrónico no es válido")
            @Size(max = 254, message = "El correo no puede exceder 254 caracteres")
            String email,

            @Size(max = 300, message = "La dirección no puede exceder 300 caracteres")
            String address
    ) {
        public Update {
            name = name != null ? name.trim() : null;
            documentNumber = documentNumber != null ? documentNumber.trim() : null;
            phone = phone != null ? phone.trim() : null;
            email = email != null ? email.trim() : null;
            address = address != null ? address.trim() : null;
        }
    }

    public record ChangeStatus(
            @NotNull(message = "El estado enabled es obligatorio")
            Boolean enabled
    ) {}

    public record Response(
            UUID id,
            String name,
            DocumentType documentType,
            String documentNumber,
            String phone,
            String email,
            String address,
            boolean enabled,
            boolean isGeneric,
            Instant createdAt,
            Instant updatedAt,
            String createdBy,
            String updatedBy,
            Long version
    ) {}

    public record QuickResponse(
            UUID id,
            String name,
            DocumentType documentType,
            String documentNumber,
            String phone,
            String email,
            String address,
            boolean enabled,
            boolean isGeneric,
            Instant createdAt,
            Instant updatedAt,
            String createdBy,
            String updatedBy,
            Long version,
            boolean created,
            boolean reused,
            String resolution
    ) {
        public static QuickResponse from(Response r, boolean created) {
            return new QuickResponse(
                    r.id(), r.name(), r.documentType(), r.documentNumber(),
                    r.phone(), r.email(), r.address(), r.enabled(), r.isGeneric(),
                    r.createdAt(), r.updatedAt(), r.createdBy(), r.updatedBy(), r.version(),
                    created, !created, created ? "CREATED" : "REUSED"
            );
        }
    }

    public record Candidate(
            UUID id,
            String name,
            DocumentType documentType,
            String documentNumber,
            String phone,
            boolean enabled,
            boolean isGeneric,
            Instant createdAt
    ) {}

    public record PurchaseSummary(
            UUID customerId,
            String customerName,
            long totalPurchasesCount,
            BigDecimal totalSpent,
            Instant lastPurchaseDate,
            BigDecimal averageTicket
    ) {}
}
