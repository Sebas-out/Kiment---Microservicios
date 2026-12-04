package com.kiments.cataloginventory.catalog.domain;

import com.kiments.cataloginventory.security.CurrentUser;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import org.springframework.security.core.context.SecurityContextHolder;

/** Only product metadata is audited; reads and stock movements do not touch it. */
public class ProductAuditListener {
    @PrePersist public void created(Product product) { product.initializeAudit(); }
    @PreUpdate public void updated(Product product) { product.markModified(); }
    static String actor() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof CurrentUser user && user.userId() != null)
            return user.userId().toString();
        return "SYSTEM";
    }
}
