package com.kiments.billing.invoice;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiments.billing.common.*;
import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.sunat.config.SunatEnvironment;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InvoiceRegisterServiceTest {
    @Test void resolvesBothCommercialFiltersBeforePaginationAndPreservesBranchScope() throws Exception {
        var queries=mock(InvoiceQueryService.class);var sales=mock(InvoiceSalesDirectory.class);var security=mock(BranchSecurityService.class);when(security.getCurrentUser()).thenReturn(new com.kiments.billing.security.CurrentUser(UUID.randomUUID(),"ADMIN",Set.of(),null,null,"Admin",false));
        var mapper=new ObjectMapper();UUID customer=UUID.randomUUID(),seller=UUID.randomUUID(),branch=UUID.randomUUID(),sale=UUID.randomUUID();
        var filter=new InvoiceRegisterService.Filter(null,InvoiceType.BOLETA,"PENDING",SunatEnvironment.BETA,customer,seller,"",null,null);
        when(security.resolveBranchScope(null)).thenReturn(branch);
        when(sales.matching(customer,seller,branch,"Bearer test")).thenReturn(Map.of(sale,mapper.readTree("{\"id\":\""+sale+"\"}")));
        when(queries.register(filter,Set.of(sale),2,10)).thenReturn(new PageResponse<>(List.of(),2,10,0,0,true));
        var result=new InvoiceRegisterService(queries,sales,security,mapper).open(filter,"Bearer test").page(2,10,false);
        assertEquals(0,result.totalElements());
        var order=inOrder(security,sales,queries);order.verify(security).resolveBranchScope(null);
        order.verify(sales).matching(customer,seller,branch,"Bearer test");order.verify(queries).register(filter,Set.of(sale),2,10);
    }
    @Test void unavailableSalesCannotSilentlyReturnFalseEmptyFilter() {
        var queries=mock(InvoiceQueryService.class);var sales=mock(InvoiceSalesDirectory.class);var security=mock(BranchSecurityService.class);when(security.getCurrentUser()).thenReturn(new com.kiments.billing.security.CurrentUser(UUID.randomUUID(),"ADMIN",Set.of(),null,null,"Admin",false));
        UUID seller=UUID.randomUUID();
        when(sales.matching(null,seller,null,"Bearer test")).thenThrow(InvoiceSalesDirectory.unavailable());
        var filter=new InvoiceRegisterService.Filter(null,null,null,null,null,seller,null,null,null);
        assertThrows(ApiException.class,()->new InvoiceRegisterService(queries,sales,security,new ObjectMapper()).open(filter,"Bearer test"));
        verifyNoInteractions(queries);
    }
    @Test void defaultsToTodayLimaAndRejectsInvalidDatesAndUnknownStatuses() {
        var filter=new InvoiceRegisterService.Filter(null,null,null,null,null,null,null,null,null);
        assertEquals(LocalDate.now(ZoneId.of("America/Lima")),filter.fromDate());assertEquals(filter.fromDate(),filter.toDate());
        assertThrows(ApiException.class,()->new InvoiceRegisterService.Filter(null,null,null,null,null,null,null,LocalDate.of(2026,12,3),LocalDate.of(2026,12,2)));
        assertThrows(ApiException.class,()->InvoiceRegisterService.statuses("arbitrary"));
        assertEquals(Set.of(InvoiceStatus.ACCEPTED,InvoiceStatus.ACCEPTED_WITH_OBSERVATIONS),InvoiceRegisterService.statuses("ACCEPTED"));
        assertTrue(InvoiceRegisterService.statuses("PENDING").contains(InvoiceStatus.UNKNOWN));
        assertTrue(InvoiceRegisterService.statuses("PENDING").contains(InvoiceStatus.VOID_PENDING));
        assertFalse(InvoiceRegisterService.statuses("VOIDED").contains(InvoiceStatus.VOID_PENDING));
    }

    @Test void sellerFilterIsForcedToAuthenticatedUserBeforePagination() {
        var queries=mock(InvoiceQueryService.class);var sales=mock(InvoiceSalesDirectory.class);var security=mock(BranchSecurityService.class);
        UUID user=UUID.randomUUID(),branch=UUID.randomUUID(),owned=UUID.randomUUID();
        when(security.getCurrentUser()).thenReturn(new com.kiments.billing.security.CurrentUser(user,"VENTAS",Set.of("INVOICE_READ"),branch,null,"Seller",false));
        when(security.resolveBranchScope(null)).thenReturn(branch);
        when(sales.matching(null,user,branch,"Bearer test")).thenReturn(Map.of(owned,new ObjectMapper().createObjectNode()));
        var filter=new InvoiceRegisterService.Filter(null,null,null,null,null,UUID.randomUUID(),null,null,null);
        when(queries.register(filter,Set.of(owned),0,10)).thenReturn(new PageResponse<>(List.of(),0,10,0,0,true));
        new InvoiceRegisterService(queries,sales,security,new ObjectMapper()).open(filter,"Bearer test").page(0,10,false);
        verify(sales).matching(null,user,branch,"Bearer test");verify(queries).register(filter,Set.of(owned),0,10);
    }
}
