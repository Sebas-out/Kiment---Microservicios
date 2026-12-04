package com.kiments.billing.security;

import java.util.Set;
import java.util.UUID;

public record CurrentUser(
        UUID userId,
        String role,
        Set<String> permissions,
        UUID branchId,
        UUID familyId,
        String displayName,
        boolean serviceAccount
) {
    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(role);
    }

    public boolean hasPermission(String code) {
        return permissions != null && permissions.contains(code);
    }
}
