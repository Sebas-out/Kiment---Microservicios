package com.kiments.salescustomers.sales.service;

import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.sales.repository.*;
import com.kiments.salescustomers.security.*;
import com.kiments.salescustomers.ports.inventory.InventoryClientPort;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.audit.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;
import java.util.*;

/** Durable user-authorized continuation. HTTP calls occur between short local transactions, never inside them. */
@Service
public class SaleCancellationService {
 public record Response(UUID id,UUID saleId,UUID invoiceId,String state,String reason,String message,Instant updatedAt){}
 private record Work(UUID saleId,UUID invoiceId,String reason,boolean notDelivered,InventoryClientPort.SaleStockReturnRequest stock,boolean returnNeeded){}
 private final SaleRepository sales;private final SaleCancellationRepository jobs;private final FiscalCancellationClient fiscal;
 private final InventoryClientPort inventory;private final BranchSecurityService security;private final AuditService audit;private final TransactionTemplate tx;
 public SaleCancellationService(SaleRepository sales,SaleCancellationRepository jobs,FiscalCancellationClient fiscal,InventoryClientPort inventory,BranchSecurityService security,AuditService audit,PlatformTransactionManager tm){this.sales=sales;this.jobs=jobs;this.fiscal=fiscal;this.inventory=inventory;this.security=security;this.audit=audit;tx=new TransactionTemplate(tm);}
 public Response status(UUID saleId){return tx.execute(t->{requireSale(saleId);return response(requireJob(saleId));});}
 public Response start(UUID saleId,UUID invoiceId,String reason,boolean goodsReturned,boolean notDelivered,CurrentUser user,String auth){
  if(!goodsReturned)throw new ApiException(HttpStatus.BAD_REQUEST,"GOODS_RETURN_NOT_CONFIRMED","Confirma que toda la mercadería quedó o regresó físicamente a la sucursal.");
  if(reason==null||reason.isBlank()||reason.length()>200)throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_CANCEL_REASON","Indica un motivo de hasta 200 caracteres.");
  tx.executeWithoutResult(t->{requireSale(saleId);});
  var invoice=fiscal.invoice(invoiceId,auth);
  if(!saleId.toString().equals(invoice.path("saleId").asText()))throw new ApiException(HttpStatus.CONFLICT,"INVOICE_SALE_MISMATCH","El comprobante no corresponde a la venta.");
  if(!Set.of("ACCEPTED","ACCEPTED_WITH_OBSERVATIONS","VOID_PENDING","VOIDED").contains(invoice.path("status").asText()))throw new ApiException(HttpStatus.CONFLICT,"FISCAL_STATUS_NOT_CANCELLABLE","Primero debe resolverse la emisión del comprobante.");
  if(!notDelivered&&!Set.of("VOID_PENDING","VOIDED").contains(invoice.path("status").asText()))throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,"CREDIT_NOTE_REQUIRED","Si el comprobante ya fue otorgado al cliente corresponde evaluar una nota de crédito.");
  tx.executeWithoutResult(t->{var sale=requireSale(saleId);var existing=jobs.findBySaleId(saleId);if(existing.isPresent()){if(!existing.get().getInvoiceId().equals(invoiceId)||!existing.get().getReason().equals(reason.trim()))throw new ApiException(HttpStatus.CONFLICT,"CANCELLATION_REQUEST_CONFLICT","Existe una cancelación registrada. Continúa la operación existente.");return;}
   if(sale.getCommercialStatus()!=CommercialStatus.CONFIRMED)throw new ApiException(HttpStatus.CONFLICT,"SALE_NOT_CONFIRMED","Solo se puede cancelar una venta confirmada.");
   if(sale.getInventoryStatus()!=InventoryStatus.DEDUCTED&&sale.getInventoryStatus()!=InventoryStatus.RETURNED)throw new ApiException(HttpStatus.CONFLICT,"INVENTORY_STATE_UNRESOLVED","Resuelve el estado de inventario antes de cancelar la venta.");
   var job=new SaleCancellation(saleId,invoiceId,reason.trim(),user.userId(),notDelivered);jobs.saveAndFlush(job);audit.log("Sale",saleId,"REQUEST_FISCAL_CANCEL",user.userId().toString(),"Mercadería confirmada en sucursal. Comprobante="+invoiceId);
  });
  return advance(saleId,user,auth);
 }
 public Response advance(UUID saleId,CurrentUser user,String auth){
  Work work=tx.execute(t->{var sale=requireSale(saleId);var job=requireJob(saleId);if(job.getState()==SaleCancellation.State.COMPLETED)return null;
   if(job.getLockedUntil()!=null&&job.getLockedUntil().isAfter(Instant.now()))return null;
   job.lease(Instant.now().plusSeconds(90));
   var items=sale.getItems().stream().map(item->new InventoryClientPort.SaleStockItem(item.getVariantId(),item.getQuantity())).toList();
   return new Work(saleId,job.getInvoiceId(),job.getReason(),job.isNotDelivered(),new InventoryClientPort.SaleStockReturnRequest(saleId,sale.getBranchId(),sale.getDocumentNumber()!=null?sale.getDocumentNumber():sale.getOrderNumber(),job.getReason(),items),sale.getInventoryStatus()!=InventoryStatus.RETURNED);
  });
  if(work==null)return status(saleId);
  try {
   var invoice=fiscal.invoice(work.invoiceId(),auth);
   if(!saleId.toString().equals(invoice.path("saleId").asText()))throw new ApiException(HttpStatus.CONFLICT,"INVOICE_SALE_MISMATCH","El comprobante no corresponde a esta venta.");
   var state=fiscal.state(work.invoiceId(),auth);String documentState=invoice.path("status").asText();
   if(!"VOIDED".equals(documentState)){
    if("REJECTED".equals(state.path("operationStatus").asText())){update(saleId,SaleCancellation.State.FISCAL_REJECTED,"SUNAT rechazó la baja. No se ha devuelto stock.");return status(saleId);}
    if("UNKNOWN".equals(state.path("operationStatus").asText())&&state.path("requiresAttention").asBoolean()){update(saleId,SaleCancellation.State.NEEDS_ATTENTION,"El envío fiscal requiere conciliación. No se devuelve stock mientras el resultado sea incierto.");return status(saleId);}
    if(Set.of("ACCEPTED","ACCEPTED_WITH_OBSERVATIONS").contains(documentState))fiscal.request(work.invoiceId(),work.reason(),work.notDelivered(),auth);
    update(saleId,SaleCancellation.State.WAITING_FISCAL,"Esperando la aceptación de la baja fiscal. El stock sigue descontado.");return status(saleId);
   }
   fiscal.requireNoReplacement(saleId,work.invoiceId(),auth);
   update(saleId,SaleCancellation.State.READY_TO_RETURN,"Baja aceptada. Completando devolución de inventario.");
   if(work.returnNeeded()){
    // Replay the same full-return request: a generic RETURNED status could describe a partial return.
    var result=inventory.returnStock(work.stock(),"fiscal-cancel-"+saleId,auth);
    if(result==null||!saleId.equals(result.saleId())||!"RETURNED".equals(result.status()))throw new ApiException(HttpStatus.BAD_GATEWAY,"INVENTORY_INVALID_RESPONSE","Inventario no confirmó la devolución. La venta continúa pendiente.");
   }
   tx.executeWithoutResult(t->{var sale=requireSale(saleId);var job=requireJob(saleId);if(job.getState()==SaleCancellation.State.COMPLETED)return;
    sale.setInventoryStatus(InventoryStatus.RETURNED);sale.setFiscalStatus(FiscalStatus.ANNULLED);sale.setCommercialStatus(CommercialStatus.CANCELLED);sale.setInternalDocumentStatus(InternalDocumentStatus.ANNULLED);sale.setCancelReason(job.getReason());sale.setCancelledAt(Instant.now());sale.setCancelledBy(job.getRequestedBy().toString());job.update(SaleCancellation.State.COMPLETED,"Venta cancelada y stock devuelto. La devolución de dinero se gestiona por separado.");audit.log("Sale",saleId,"COMPLETE_FISCAL_CANCEL",user.userId().toString(),"Stock RETURNED. Comprobante="+job.getInvoiceId());
   });
   return status(saleId);
  } finally {tx.executeWithoutResult(t->{requireSale(saleId);requireJob(saleId).lease(null);});}
 }
 private void update(UUID saleId,SaleCancellation.State state,String message){tx.executeWithoutResult(t->{requireSale(saleId);var job=requireJob(saleId);job.update(state,message);});}
 private Sale requireSale(UUID id){var sale=sales.findLockedById(id).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"SALE_NOT_FOUND","Venta no encontrada"));security.enforceSaleAccess(sale);return sale;}
 private SaleCancellation requireJob(UUID id){return jobs.findBySaleId(id).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"CANCELLATION_NOT_FOUND","No hay una cancelación registrada para esta venta."));}
 private Response response(SaleCancellation job){return new Response(job.getId(),job.getSaleId(),job.getInvoiceId(),job.getState().name(),job.getReason(),job.getMessage(),job.getUpdatedAt());}
}
