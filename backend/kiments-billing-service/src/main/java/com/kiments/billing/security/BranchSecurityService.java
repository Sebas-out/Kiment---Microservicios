package com.kiments.billing.security;

import com.kiments.billing.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class BranchSecurityService {

    public CurrentUser getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof CurrentUser user)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Usuario no autenticado");
        }
        return user;
    }

    public UUID resolveBranchScope(UUID requestedBranchId) {
        CurrentUser user = getCurrentUser();
        if (user.isAdmin() || user.serviceAccount()) {
            return requestedBranchId;
        }
        UUID assigned = user.branchId();
        if (assigned == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "BRANCH_NOT_ASSIGNED",
                    "El usuario operativo no tiene sucursal asignada");
        }
        if (requestedBranchId != null && !requestedBranchId.equals(assigned)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "BRANCH_ACCESS_DENIED",
                    "No tiene autorización para operar sobre la sucursal solicitada");
        }
        return assigned;
    }

    public void enforceBranchAccess(UUID targetBranchId) {
        CurrentUser user = getCurrentUser();
        if (user.isAdmin() || user.serviceAccount()) {
            return;
        }
        if (user.branchId() == null || !user.branchId().equals(targetBranchId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "BRANCH_ACCESS_DENIED",
                    "No tiene autorización para consultar o modificar documentos de esta sucursal");
        }
    }
}
