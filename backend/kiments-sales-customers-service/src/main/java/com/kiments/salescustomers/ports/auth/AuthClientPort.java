package com.kiments.salescustomers.ports.auth;

import java.util.List;
import java.util.UUID;

public interface AuthClientPort {

    record AuthUserProfile(
            UUID id,
            String firstName,
            String lastName,
            String email,
            String role,
            boolean enabled,
            UUID branchId,
            List<String> permissions
    ) {
        public String fullName() {
            String f = firstName != null ? firstName.trim() : "";
            String l = lastName != null ? lastName.trim() : "";
            String combined = (f + " " + l).trim();
            if (!combined.isEmpty()) {
                return combined;
            }
            return email != null && !email.isBlank() ? email.trim() : null;
        }
    }

    record BranchInfo(
            UUID id,
            String code,
            String name,
            String city,
            String branchType,
            boolean enabled
    ) {}

    AuthUserProfile validateSession(String bearerToken);

    AuthUserProfile getCurrentUserProfile(String bearerToken);

    BranchInfo getBranch(UUID branchId, String bearerToken);
}
