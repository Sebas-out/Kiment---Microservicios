package com.kiments.salescustomers.sales;

import com.fasterxml.jackson.databind.*;
import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.customers.domain.*;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.ports.inventory.InventoryClientPort;
import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.sales.repository.*;
import com.kiments.salescustomers.sales.service.*;
import com.kiments.salescustomers.security.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@DataJpaTest @ActiveProfiles("test")
@AutoConfigureTestDatabase(replace=AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties={"spring.datasource.url=jdbc:h2:mem:fiscal_cancel_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;INIT=CREATE SCHEMA IF NOT EXISTS sales","spring.jpa.properties.hibernate.hbm2ddl.create_namespaces=true"})
@Import(SaleCancellationService.class)
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class SaleCancellationJpaTest {
 @Autowired SaleRepository sales;@Autowired SaleCancellationRepository jobs;@Autowired CustomerRepository customers;@Autowired SaleCancellationService service;
 @MockitoBean FiscalCancellationClient fiscal;@MockitoBean InventoryClientPort inventory;@MockitoBean BranchSecurityService security;@MockitoBean AuditService audit;
 private static final AtomicLong sequence=new AtomicLong(1000);
 private UUID id,invoice,branch;private CurrentUser user;private final ObjectMapper mapper=new ObjectMapper();private AtomicReference<String> invoiceState;
 @BeforeEach void setup() throws Exception {
  reset(fiscal,inventory,security,audit);id=UUID.randomUUID();invoice=UUID.randomUUID();branch=UUID.randomUUID();user=new CurrentUser(UUID.randomUUID(),"ADMIN",Set.of("SALE_CANCEL","INVOICE_VOID","INVOICE_READ"),null,null);invoiceState=new AtomicReference<>("ACCEPTED");
  var customer=customers.saveAndFlush(new Customer(UUID.randomUUID(),"Cliente",DocumentType.SIN_DOCUMENTO,null,null,null,null,true,false,"TEST"));
  var sale=new Sale(id,"TEST-"+id,sequence.incrementAndGet(),SaleDocumentType.BOLETA,branch,"Sucursal de prueba",user.userId(),"Vendedor",customer,"Cliente","SIN_DOCUMENTO",null,null,null,null,new BigDecimal("70"),DiscountType.NONE,BigDecimal.ZERO,BigDecimal.ZERO,new BigDecimal("70"),null,null);
  sale.setCommercialStatus(CommercialStatus.CONFIRMED);sale.setInventoryStatus(InventoryStatus.DEDUCTED);sale.setFiscalStatus(FiscalStatus.EMITTED);sale.setDocumentNumber("B001-00000002");
  sale.getItems().add(new SaleItem(UUID.randomUUID(),sale,1,UUID.randomUUID(),UUID.randomUUID(),"Polo","SKU-TEST","Azul","M",2,PriceType.REGULAR,new BigDecimal("35"),new BigDecimal("70"),BigDecimal.ZERO,new BigDecimal("70")));
  sales.saveAndFlush(sale);
  when(fiscal.invoice(eq(invoice),anyString())).thenAnswer(call->{assertFalse(TransactionSynchronizationManager.isActualTransactionActive());return mapper.readTree("{\"saleId\":\""+id+"\",\"status\":\""+invoiceState.get()+"\"}");});
  when(fiscal.state(eq(invoice),anyString())).thenAnswer(call->{assertFalse(TransactionSynchronizationManager.isActualTransactionActive());return mapper.readTree("{\"operationStatus\":\"NONE\"}");});
  doAnswer(call->{assertFalse(TransactionSynchronizationManager.isActualTransactionActive());return null;}).when(fiscal).requireNoReplacement(any(),any(),anyString());
  when(inventory.getOperationStatus(eq(id),anyString())).thenAnswer(call->{assertFalse(TransactionSynchronizationManager.isActualTransactionActive());return null;});
  when(inventory.returnStock(any(),anyString(),anyString())).thenAnswer(call->{assertFalse(TransactionSynchronizationManager.isActualTransactionActive());return new InventoryClientPort.SaleStockReturnResponse(UUID.randomUUID(),id,"RETURNED",Instant.now());});
 }
 @Test void pendingFiscalVoidDoesNotRestockAndAcceptedVoidReturnsOnce() {
  var pending=service.start(id,invoice,"Venta cancelada",true,true,user,"Bearer test");assertEquals("WAITING_FISCAL",pending.state());verify(inventory,never()).returnStock(any(),anyString(),anyString());assertEquals(InventoryStatus.DEDUCTED,sales.findById(id).orElseThrow().getInventoryStatus());
  invoiceState.set("VOIDED");var done=service.advance(id,user,"Bearer test");assertEquals("COMPLETED",done.state());var sale=sales.findById(id).orElseThrow();assertEquals(CommercialStatus.CANCELLED,sale.getCommercialStatus());assertEquals(InventoryStatus.RETURNED,sale.getInventoryStatus());assertEquals(FiscalStatus.ANNULLED,sale.getFiscalStatus());
  service.advance(id,user,"Bearer test");verify(inventory,times(1)).returnStock(any(),eq("fiscal-cancel-"+id),anyString());
 }
 @Test void timeoutAfterInventoryAppliedIsRecoveredWithoutReturningTwice() {
  invoiceState.set("VOIDED");var stockApplications=new AtomicInteger();var seenKeys=new ArrayList<String>();
  when(inventory.returnStock(any(),anyString(),anyString())).thenAnswer(call->{seenKeys.add(call.getArgument(1));if(stockApplications.get()==0){stockApplications.incrementAndGet();throw new RuntimeException("response lost after return");}return new InventoryClientPort.SaleStockReturnResponse(UUID.randomUUID(),id,"RETURNED",Instant.now());});
  assertThrows(RuntimeException.class,()->service.start(id,invoice,"Venta cancelada",true,true,user,"Bearer test"));
  assertEquals(CommercialStatus.CONFIRMED,sales.findById(id).orElseThrow().getCommercialStatus());assertEquals("READY_TO_RETURN",service.status(id).state());
  assertEquals("COMPLETED",service.advance(id,user,"Bearer test").state());assertEquals(1,stockApplications.get());assertEquals(List.of("fiscal-cancel-"+id,"fiscal-cancel-"+id),seenKeys);
 }

 @Test void rejectedOrUnknownFiscalResultsNeverReturnStock() throws Exception {
  service.start(id,invoice,"Venta cancelada",true,true,user,"Bearer test");
  when(fiscal.state(eq(invoice),anyString())).thenReturn(mapper.readTree("{\"operationStatus\":\"REJECTED\"}"));
  assertEquals("FISCAL_REJECTED",service.advance(id,user,"Bearer test").state());verify(inventory,never()).returnStock(any(),anyString(),anyString());assertEquals(CommercialStatus.CONFIRMED,sales.findById(id).orElseThrow().getCommercialStatus());
 }
 @Test void unknownFiscalOutcomeNeedsAttentionAndNeverRestocks() throws Exception {
  service.start(id,invoice,"Motivo",true,true,user,"Bearer test");
  when(fiscal.state(eq(invoice),anyString())).thenReturn(mapper.readTree("{\"operationStatus\":\"UNKNOWN\",\"requiresAttention\":true}"));
  assertEquals("NEEDS_ATTENTION",service.advance(id,user,"Bearer test").state());verify(inventory,never()).returnStock(any(),anyString(),anyString());
  invoiceState.set("VOIDED");assertEquals("COMPLETED",service.advance(id,user,"Bearer test").state());
 }
 @Test void physicalConfirmationBranchAccessAndReplacementAreEnforced() {
  assertThrows(ApiException.class,()->service.start(id,invoice,"Motivo",false,true,user,"Bearer test"));
  assertTrue(jobs.findBySaleId(id).isEmpty());
  doThrow(new ApiException(org.springframework.http.HttpStatus.FORBIDDEN,"BRANCH_ACCESS_DENIED","Denied")).when(security).enforceSaleAccess(any());
  assertThrows(ApiException.class,()->service.start(id,invoice,"Motivo",true,true,user,"Bearer test"));
  reset(security);invoiceState.set("VOIDED");doThrow(new ApiException(org.springframework.http.HttpStatus.CONFLICT,"ACTIVE_REPLACEMENT_EXISTS","Otra factura activa")).when(fiscal).requireNoReplacement(any(),any(),anyString());
  assertThrows(ApiException.class,()->service.start(id,invoice,"Motivo",true,true,user,"Bearer test"));verify(inventory,never()).returnStock(any(),anyString(),anyString());
 }
 @Test void simultaneousContinuationClaimsOnlyOneInventoryReturn() throws Exception {
  service.start(id,invoice,"Motivo",true,true,user,"Bearer test");invoiceState.set("VOIDED");
  var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
  when(inventory.returnStock(any(),anyString(),anyString())).thenAnswer(call->{entered.countDown();assertTrue(release.await(8,TimeUnit.SECONDS));return new InventoryClientPort.SaleStockReturnResponse(UUID.randomUUID(),id,"RETURNED",Instant.now());});
  var pool=Executors.newFixedThreadPool(2);
  try{var first=pool.submit(()->service.advance(id,user,"Bearer test"));assertTrue(entered.await(8,TimeUnit.SECONDS));var second=pool.submit(()->service.advance(id,user,"Bearer test"));assertNotEquals("COMPLETED",second.get(5,TimeUnit.SECONDS).state());release.countDown();assertEquals("COMPLETED",first.get(8,TimeUnit.SECONDS).state());verify(inventory,times(1)).returnStock(any(),anyString(),anyString());}finally{release.countDown();pool.shutdownNow();}
 }
}
