package com.kiments.salescustomers.customers.domain;

import com.kiments.salescustomers.exception.ApiException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.util.Locale;

/**
 * Lista blanca estricta de ordenación nativa para clientes.
 * Nunca se interpolan expresiones recibidas del usuario en consultas SQL o JPQL.
 */
public enum CustomerSortOption {
    CREATED_AT_DESC("createdAt", Sort.Direction.DESC),
    CREATED_AT_ASC("createdAt", Sort.Direction.ASC),
    NAME_ASC("name", Sort.Direction.ASC),
    NAME_DESC("name", Sort.Direction.DESC);

    private final String field;
    private final Sort.Direction direction;

    CustomerSortOption(String field, Sort.Direction direction) {
        this.field = field;
        this.direction = direction;
    }

    public String getField() {
        return field;
    }

    public Sort.Direction getDirection() {
        return direction;
    }

    public boolean isNameSort() {
        return this == NAME_ASC || this == NAME_DESC;
    }

    public boolean isAscending() {
        return direction == Sort.Direction.ASC;
    }

    public static CustomerSortOption resolve(String sortBy, String sortDir, String nameOrder) {
        boolean hasSortBy = sortBy != null && !sortBy.isBlank();
        boolean hasSortDir = sortDir != null && !sortDir.isBlank();
        boolean hasNameOrder = nameOrder != null && !nameOrder.isBlank();

        if (!hasSortBy) {
            if (hasNameOrder) {
                return switch (nameOrder.trim().toLowerCase(Locale.ROOT)) {
                    case "asc" -> NAME_ASC;
                    case "desc" -> NAME_DESC;
                    default -> throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT_PARAMETER",
                            "Valor no permitido para nameOrder: '" + nameOrder + "'. Valores permitidos: asc, desc");
                };
            }
            if (hasSortDir) {
                return switch (sortDir.trim().toLowerCase(Locale.ROOT)) {
                    case "asc" -> CREATED_AT_ASC;
                    case "desc" -> CREATED_AT_DESC;
                    default -> throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT_PARAMETER",
                            "Dirección de ordenación no permitida: '" + sortDir + "'. Valores permitidos: asc, desc");
                };
            }
            return CREATED_AT_DESC;
        }

        String normalizedField = sortBy.trim().toLowerCase(Locale.ROOT);
        Sort.Direction resolvedDirection;
        if (hasSortDir) {
            resolvedDirection = switch (sortDir.trim().toLowerCase(Locale.ROOT)) {
                case "asc" -> Sort.Direction.ASC;
                case "desc" -> Sort.Direction.DESC;
                default -> throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT_PARAMETER",
                        "Dirección de ordenación no permitida: '" + sortDir + "'. Valores permitidos: asc, desc");
            };
        } else {
            resolvedDirection = "name".equals(normalizedField) ? Sort.Direction.ASC : Sort.Direction.DESC;
        }

        return switch (normalizedField) {
            case "name" -> resolvedDirection == Sort.Direction.ASC ? NAME_ASC : NAME_DESC;
            case "createdat", "created_at" -> resolvedDirection == Sort.Direction.ASC ? CREATED_AT_ASC : CREATED_AT_DESC;
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT_PARAMETER",
                    "Campo de ordenación no permitido: '" + sortBy + "'. Valores permitidos: name, createdAt");
        };
    }
}
