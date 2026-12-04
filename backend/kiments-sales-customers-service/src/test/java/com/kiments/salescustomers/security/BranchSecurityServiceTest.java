package com.kiments.salescustomers.security;

import com.kiments.salescustomers.exception.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BranchSecurityServiceTest {

    private BranchSecurityService branchSecurityService;
    private UUID myBranchId;
    private UUID otherBranchId;

    @BeforeEach
    void setUp() {
        branchSecurityService = new BranchSecurityService();
        myBranchId = UUID.randomUUID();
        otherBranchId = UUID.randomUUID();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Usuario operativo sólo puede acceder a su sucursal asignada")
    void testOperationalUserRestrictedToAssignedBranch() {
        CurrentUser cashier = new CurrentUser(UUID.randomUUID(), "VENTAS", Set.of("SALE_CREATE"), myBranchId, null);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(cashier, null));

        assertTrue(branchSecurityService.canAccessBranch(myBranchId));
        assertFalse(branchSecurityService.canAccessBranch(otherBranchId));

        assertDoesNotThrow(() -> branchSecurityService.enforceBranchAccess(myBranchId));

        ApiException ex = assertThrows(ApiException.class, () -> branchSecurityService.enforceBranchAccess(otherBranchId));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("BRANCH_ACCESS_DENIED", ex.getErrorCode());
    }

    @Test
    @DisplayName("Usuario ADMIN tiene alcance global sobre todas las sucursales")
    void testAdminHasGlobalBranchAccess() {
        CurrentUser admin = new CurrentUser(UUID.randomUUID(), "ADMIN", Set.of(), null, null);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(admin, null));

        assertTrue(branchSecurityService.canAccessBranch(myBranchId));
        assertTrue(branchSecurityService.canAccessBranch(otherBranchId));
        assertDoesNotThrow(() -> branchSecurityService.enforceBranchAccess(otherBranchId));

        assertEquals(otherBranchId, branchSecurityService.resolveBranchScope(otherBranchId));
        assertNull(branchSecurityService.resolveBranchScope(null));
    }

    @Test
    @DisplayName("Sucursal de tipo ALMACEN debe ser rechazada para ventas POS")
    void testWarehouseBranchTypeRejectedForPosSales() {
        ApiException ex = assertThrows(ApiException.class, () ->
                branchSecurityService.validateBranchForPos("ALMACEN", true)
        );
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertEquals("BRANCH_TYPE_INVALID_FOR_SALES", ex.getErrorCode());
    }

    @Test
    @DisplayName("Sucursal deshabilitada debe ser rechazada")
    void testDisabledBranchRejected() {
        ApiException ex = assertThrows(ApiException.class, () ->
                branchSecurityService.validateBranchForPos("VENTA", false)
        );
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertEquals("BRANCH_DISABLED", ex.getErrorCode());
    }

    @Test void sellerCannotOverrideScopeOrReadAnotherSaleAtTheSameBranch() {
        UUID seller=UUID.randomUUID();
        var user=new CurrentUser(seller,"VENTAS",Set.of("SALE_READ"),myBranchId,null);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user,null));
        assertEquals(seller,branchSecurityService.resolveSellerScope(null));
        assertThrows(ApiException.class,()->branchSecurityService.resolveSellerScope(UUID.randomUUID()));
        var sale=org.mockito.Mockito.mock(com.kiments.salescustomers.sales.domain.Sale.class);
        org.mockito.Mockito.when(sale.getBranchId()).thenReturn(myBranchId);
        org.mockito.Mockito.when(sale.getSellerId()).thenReturn(UUID.randomUUID());
        assertThrows(ApiException.class,()->branchSecurityService.enforceSaleAccess(sale));
        org.mockito.Mockito.when(sale.getSellerId()).thenReturn(seller);
        assertDoesNotThrow(()->branchSecurityService.enforceSaleAccess(sale));
    }
}
