package com.kiments.salescustomers.security;

import com.kiments.salescustomers.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service("branchSecurity")
public class BranchSecurityService {

    public CurrentUser getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CurrentUser user) {
            return user;
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Sesión de usuario no encontrada o no autenticada");
    }

    public boolean canAccessBranch(UUID targetBranchId) {
        if (targetBranchId == null) {
            return false;
        }
        CurrentUser user = getCurrentUser();
        return user.canAccessBranch(targetBranchId);
    }

    public void enforceBranchAccess(UUID targetBranchId) {
        if (!canAccessBranch(targetBranchId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "BRANCH_ACCESS_DENIED",
                    "No tiene autorización para operar o consultar la sucursal especificada");
        }
    }

    public UUID resolveBranchScope(UUID requestedBranchId) {
        CurrentUser user = getCurrentUser();
        if (user.isAdmin()) {
            return requestedBranchId; // ADMIN can choose any branch or null for all
        }
        // Non-admin can ONLY query/operate their own assigned branch
        if (requestedBranchId != null && !requestedBranchId.equals(user.branchId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "BRANCH_ACCESS_DENIED",
                    "No tiene permisos para acceder a una sucursal distinta a la suya asignada");
        }
        return user.branchId();
    }

    /** Personal sales scope is enforced independently of client filters. */
    public UUID resolveSellerScope(UUID requested) {
        CurrentUser user = getCurrentUser();
        if (user.isAdmin()) return requested;
        if (user.userId() == null || user.branchId() == null)
            throw new ApiException(HttpStatus.FORBIDDEN, "SELLER_NOT_ASSIGNED", "No tienes una sucursal asignada.");
        if (requested != null && !requested.equals(user.userId()))
            throw new ApiException(HttpStatus.FORBIDDEN, "SELLER_ACCESS_DENIED", "Solo puedes consultar tus propias ventas.");
        return user.userId();
    }

    public void enforceSaleAccess(com.kiments.salescustomers.sales.domain.Sale sale) {
        enforceBranchAccess(sale.getBranchId());
        CurrentUser user = getCurrentUser();
        if (!user.isAdmin() && !user.userId().equals(sale.getSellerId()))
            throw new ApiException(HttpStatus.FORBIDDEN, "SELLER_ACCESS_DENIED", "Solo puedes consultar tus propias ventas.");
    }

    public void validateBranchForPos(String branchType, boolean enabled) {
        if (!enabled) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BRANCH_DISABLED",
                    "La sucursal especificada se encuentra deshabilitada y no puede registrar ventas");
        }
        if ("ALMACEN".equalsIgnoreCase(branchType)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BRANCH_TYPE_INVALID_FOR_SALES",
                    "Una sucursal de tipo ALMACEN no puede utilizarse para ventas POS. Solo se admiten locales de tipo VENTA o MIXTO.");
        }
    }
}
