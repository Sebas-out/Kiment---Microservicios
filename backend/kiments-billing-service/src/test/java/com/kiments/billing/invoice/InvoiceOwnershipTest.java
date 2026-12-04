package com.kiments.billing.invoice;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.kiments.billing.security.*;
import com.kiments.billing.common.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.*;
import java.util.*;
class InvoiceOwnershipTest {
 @AfterEach void cleanup(){RequestContextHolder.resetRequestAttributes();}
 @Test void guessedInvoiceIdCannotReadAnotherSellersDocuments() {
  UUID user=UUID.randomUUID(),branch=UUID.randomUUID(),id=UUID.randomUUID(),sale=UUID.randomUUID();
  var security=mock(BranchSecurityService.class);var sales=mock(InvoiceSalesDirectory.class);var repo=mock(InvoiceRepository.class);var invoice=mock(Invoice.class);
  when(security.getCurrentUser()).thenReturn(new CurrentUser(user,"VENTAS",Set.of("INVOICE_READ"),branch,null,"Seller",false));
  when(repo.findById(id)).thenReturn(Optional.of(invoice));when(invoice.getBranchId()).thenReturn(branch);when(invoice.getSaleId()).thenReturn(sale);
  var request=new MockHttpServletRequest();request.addHeader("Authorization","Bearer caller");RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  var data=new ObjectMapper().createObjectNode().put("sellerId",UUID.randomUUID().toString()).put("branchId",branch.toString());
  when(sales.get("/api/v1/sales/"+sale,"Bearer caller")).thenReturn(data);
  var access=new InvoiceOwnership(security,sales,repo);
  assertThrows(ApiException.class,()->access.requireInvoice(id));
  data.put("sellerId",user.toString());assertDoesNotThrow(()->access.requireInvoice(id));
 }
 @Test void internalWorkersDoNotRequireCallerHttpContext(){
  var security=mock(BranchSecurityService.class);var sales=mock(InvoiceSalesDirectory.class);var repo=mock(InvoiceRepository.class);
  when(security.getCurrentUser()).thenReturn(new CurrentUser(UUID.randomUUID(),"SERVICE",Set.of(),null,null,"Worker",true));
  assertDoesNotThrow(()->new InvoiceOwnership(security,sales,repo).requireInvoice(UUID.randomUUID()));verifyNoInteractions(sales,repo);
 }
}
