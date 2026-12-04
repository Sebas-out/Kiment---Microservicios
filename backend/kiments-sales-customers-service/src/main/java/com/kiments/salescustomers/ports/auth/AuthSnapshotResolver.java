package com.kiments.salescustomers.ports.auth;

import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * Utilidad compartida para resolver nombres legibles (vendedor y sucursal) a partir
 * de los contratos autorizados de Auth sin consultar directamente tablas del esquema auth.
 */
public final class AuthSnapshotResolver {

    private static final Logger log = LoggerFactory.getLogger(AuthSnapshotResolver.class);

    private AuthSnapshotResolver() {}

    public static String resolveSellerName(AuthClientPort authClient, CurrentUser currentUser, String bearerToken) {
        if (currentUser.displayName() != null && !currentUser.displayName().isBlank()) {
            return currentUser.displayName().trim();
        }
        if (bearerToken != null && !bearerToken.isBlank()) {
            AuthClientPort.AuthUserProfile profile = authClient.getCurrentUserProfile(bearerToken);
            if (profile != null) {
                String fullName = profile.fullName();
                if (fullName != null && !fullName.isBlank()) {
                    return fullName;
                }
            }
        }
        return "Usuario " + currentUser.userId();
    }

    public static String resolveBranchName(AuthClientPort authClient,
                                           BranchSecurityService securityService,
                                           UUID branchId,
                                           String bearerToken,
                                           boolean enforcePosRules) {
        String branchName = "Sucursal " + branchId;
        try {
            AuthClientPort.BranchInfo branchInfo = authClient.getBranch(branchId, bearerToken);
            if (branchInfo != null) {
                if (enforcePosRules) {
                    securityService.validateBranchForPos(branchInfo.branchType(), branchInfo.enabled());
                }
                if (branchInfo.name() != null && !branchInfo.name().isBlank()) {
                    branchName = branchInfo.name().trim();
                }
            }
        } catch (ApiException e) {
            if ("BRANCH_READ_FORBIDDEN".equals(e.getErrorCode())) {
                log.info("Consulta de sucursal omitida por restricciones de permiso en Auth (BRANCH_READ). Se procede con branchId {}", branchId);
            } else {
                throw e;
            }
        }
        return branchName;
    }
}
