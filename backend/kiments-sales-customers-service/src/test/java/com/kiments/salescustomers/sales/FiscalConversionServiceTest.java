package com.kiments.salescustomers.sales;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.kiments.salescustomers.sales.service.FiscalConversionService;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.config.BillingClientProperties;
import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.exception.ApiException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.util.*;
class FiscalConversionServiceTest {
 @Test void rejectsNonFiscalTypesBeforeAnyMutation(){
  var sales=mock(SaleRepository.class);var customers=mock(CustomerRepository.class);var security=mock(BranchSecurityService.class);
  var service=new FiscalConversionService(sales,customers,security,mock(PlatformTransactionManager.class),new BillingClientProperties());
  assertThrows(ApiException.class,()->service.convert(UUID.randomUUID(),"NOTA_DE_VENTA",UUID.randomUUID(),"Bearer test"));
  verifyNoInteractions(sales,customers,security);
 }
 @Test void cannotConvertUnconfirmedSale(){
  var sales=mock(SaleRepository.class);var customers=mock(CustomerRepository.class);var security=mock(BranchSecurityService.class);
  var manager=mock(PlatformTransactionManager.class);when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
  var id=UUID.randomUUID();var branch=UUID.randomUUID();var sale=mock(Sale.class);
  when(sales.findWithItemsById(id)).thenReturn(Optional.of(sale));when(sale.getBranchId()).thenReturn(branch);when(sale.getCommercialStatus()).thenReturn(CommercialStatus.DRAFT);
  var service=new FiscalConversionService(sales,customers,security,manager,new BillingClientProperties());
  assertThrows(ApiException.class,()->service.convert(id,"FACTURA",UUID.randomUUID(),"Bearer test"));
  verify(security).enforceSaleAccess(any());verifyNoInteractions(customers);verify(sales,never()).save(any());
 }
 @Test void confirmedFiscalSaleSendsSnapshotWithStableIdempotency() throws Exception {
  var sales=mock(SaleRepository.class);var customers=mock(CustomerRepository.class);var security=mock(BranchSecurityService.class);
  var manager=mock(PlatformTransactionManager.class);when(manager.getTransaction(any())).thenAnswer(i->new SimpleTransactionStatus());
  var id=UUID.randomUUID();var customerId=UUID.randomUUID();var sale=mock(Sale.class);var customer=mock(com.kiments.salescustomers.customers.domain.Customer.class);var item=mock(SaleItem.class);
  when(sales.findWithItemsById(id)).thenReturn(Optional.of(sale));when(sales.findById(id)).thenReturn(Optional.of(sale));when(customers.findById(customerId)).thenReturn(Optional.of(customer));
  when(sale.getCustomer()).thenReturn(customer);when(customer.getId()).thenReturn(customerId);when(customer.getDocumentType()).thenReturn(com.kiments.salescustomers.customers.domain.DocumentType.DNI);
  when(sale.getDocumentType()).thenReturn(SaleDocumentType.BOLETA);when(sale.getCommercialStatus()).thenReturn(CommercialStatus.CONFIRMED);when(sale.getFiscalStatus()).thenReturn(FiscalStatus.PENDING_BILLING);
  when(sale.getBranchId()).thenReturn(UUID.randomUUID());when(sale.getCustomerDocTypeSnapshot()).thenReturn("DNI");when(sale.getCustomerDocNumSnapshot()).thenReturn("12345678");when(sale.getCustomerNameSnapshot()).thenReturn("Snapshot customer");
  when(sale.getItems()).thenReturn(List.of(item));when(sale.getTotal()).thenReturn(new java.math.BigDecimal("118.00"));
  when(item.getTotal()).thenReturn(new java.math.BigDecimal("118.00"));when(item.getQuantity()).thenReturn(1);when(item.getUnitPrice()).thenReturn(new java.math.BigDecimal("118.00"));when(item.getDiscountAmount()).thenReturn(java.math.BigDecimal.ZERO);
  var received=new java.util.concurrent.atomic.AtomicReference<String>();var key=new java.util.concurrent.atomic.AtomicReference<String>();
  var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/api/v1/invoices/emit",exchange->{received.set(new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));key.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));var bytes="{\"status\":\"PENDING\",\"seriesCode\":\"B001\",\"fullDocumentNumber\":\"B001-00000001\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(202,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();});
  server.createContext("/api/v1/invoices",exchange->{var bytes=("{\"content\":[{\"saleId\":\""+id+"\",\"simulated\":true,\"status\":\"ACCEPTED\",\"fullDocumentNumber\":\"B001-00000001\",\"seriesCode\":\"B001\"}]}").getBytes(java.nio.charset.StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();});server.start();
  try{
   var config=new BillingClientProperties();config.setBaseUri("http://127.0.0.1:"+server.getAddress().getPort());
   var service=new FiscalConversionService(sales,customers,security,manager,config);service.issueConfirmed(id,"Bearer test");
   assertEquals("sale-"+id,key.get());var payload=new com.fasterxml.jackson.databind.ObjectMapper().readTree(received.get());assertEquals("Snapshot customer",payload.path("customer").path("name").asText());assertTrue(payload.path("asyncDispatch").asBoolean());assertEquals(118,payload.path("expectedTotal").asInt());verify(sale).setDocumentNumber("B001-00000001");service.status(id,"Bearer test");verify(sale).setFiscalStatus(FiscalStatus.NOT_APPLICABLE);
   when(sale.getDocumentType()).thenReturn(SaleDocumentType.NOTA_DE_VENTA);when(sale.getDocumentNumber()).thenReturn("NV01-00000015");when(sale.getSeriesCode()).thenReturn("NV01");
   when(customer.isEnabled()).thenReturn(true);when(customer.getName()).thenReturn("Selected customer");when(customer.getDocumentNumber()).thenReturn("73213223");
   service.convert(id,"BOLETA",customerId,"Bearer test");
   var converted=new com.fasterxml.jackson.databind.ObjectMapper().readTree(received.get());
   assertEquals("convert-"+id,key.get());assertEquals("NV01-00000015",converted.path("originSaleDocumentNumber").asText());assertFalse(converted.has("seriesCode"));assertEquals("73213223",converted.path("customer").path("documentNumber").asText());
   server.removeContext("/api/v1/invoices/emit");
   server.createContext("/api/v1/invoices/emit",exchange->{exchange.getRequestBody().readAllBytes();var bytes="{\"code\":\"SALE_ALREADY_HAS_ACTIVE_INVOICE\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","application/problem+json");exchange.sendResponseHeaders(409,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();});
   var conflict=assertThrows(ApiException.class,()->service.convert(id,"BOLETA",customerId,"Bearer test"));assertEquals("SALE_ALREADY_HAS_ACTIVE_INVOICE",conflict.getErrorCode());assertTrue(conflict.getMessage().contains("ya tiene un comprobante"));

  }finally{server.stop(0);}
 }

}
