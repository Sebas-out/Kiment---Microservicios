package com.kiments.billing.invoice;

import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import java.util.*;

/** HTTP ownership checks run before controller transactions, using the caller token. */
@Component
public class InvoiceOwnership {
    private final BranchSecurityService security;
    private final InvoiceSalesDirectory sales;
    private final InvoiceRepository invoices;
    public InvoiceOwnership(BranchSecurityService security, InvoiceSalesDirectory sales, InvoiceRepository invoices) {
        this.security=security;this.sales=sales;this.invoices=invoices;
    }
    boolean unrestricted(){var user=security.getCurrentUser();return user.isAdmin()||user.serviceAccount();}
    private String token(){return ((ServletRequestAttributes)RequestContextHolder.currentRequestAttributes()).getRequest().getHeader("Authorization");}
    public Set<UUID> saleIds(UUID branch){
        if(unrestricted())return null;
        return sales.matching(null,security.getCurrentUser().userId(),security.resolveBranchScope(branch),token()).keySet();
    }
    public void requireSale(UUID id){
        if(unrestricted())return;
        var sale=sales.get("/api/v1/sales/"+id,token());
        var user=security.getCurrentUser();
        if(!user.userId().toString().equals(sale.path("sellerId").asText()) || user.branchId()==null || !user.branchId().toString().equals(sale.path("branchId").asText()))throw denied();
    }
    public void requireInvoice(UUID id){
        if(unrestricted())return;
        var invoice=invoices.findById(id).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"INVOICE_NOT_FOUND","Comprobante no encontrado"));
        security.enforceBranchAccess(invoice.getBranchId());requireSale(invoice.getSaleId());
    }
    static ApiException denied(){return new ApiException(HttpStatus.FORBIDDEN,"SELLER_ACCESS_DENIED","Solo puedes consultar tus propios comprobantes.");}
}
