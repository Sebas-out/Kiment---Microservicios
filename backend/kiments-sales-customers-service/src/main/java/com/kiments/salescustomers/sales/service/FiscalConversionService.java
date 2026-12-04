package com.kiments.salescustomers.sales.service;
import com.fasterxml.jackson.databind.JsonNode;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.config.BillingClientProperties;
import com.kiments.salescustomers.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.*;
import java.math.*;
@Service
public class FiscalConversionService {
 @org.springframework.beans.factory.annotation.Autowired private com.kiments.salescustomers.sales.repository.SaleCancellationRepository cancellations;
 private final SaleRepository sales; private final CustomerRepository customers;
 private final BranchSecurityService security; private final TransactionTemplate tx; private final RestClient client;
 public FiscalConversionService(SaleRepository s,CustomerRepository c,BranchSecurityService b,PlatformTransactionManager manager,BillingClientProperties config){
  sales=s;customers=c;security=b;tx=new TransactionTemplate(manager);
  var factory=new SimpleClientHttpRequestFactory();factory.setConnectTimeout(config.getConnectTimeout());factory.setReadTimeout(config.getReadTimeout());
  client=RestClient.builder().baseUrl(config.getBaseUri()).requestFactory(factory).build();
 }
 public JsonNode status(UUID id,String authorization){
  return status(id,authorization,false);
 }
 public JsonNode status(UUID id,String authorization,boolean trusted){
  tx.executeWithoutResult(transaction->{var sale=sales.findById(id).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"SALE_NOT_FOUND","Venta no encontrada"));if(!trusted)security.enforceSaleAccess(sale);});
  JsonNode response=client.get().uri("/api/v1/invoices?saleId="+id+"&size=10").header(authorization.startsWith("Service ")?"X-Service-Token":"Authorization",authorization.startsWith("Service ")?authorization.substring(8):authorization).retrieve().body(JsonNode.class);
  if(response!=null && response.path("content").isArray() && !response.path("content").isEmpty()){
   var invoice=response.path("content").get(0);
   if(id.toString().equals(invoice.path("saleId").asText()))tx.executeWithoutResult(transaction->{var sale=sales.findById(id).orElseThrow();String state=invoice.path("status").asText();
    if(sale.getDocumentType()!=SaleDocumentType.NOTA_DE_VENTA && !invoice.path("fullDocumentNumber").asText().isBlank()){sale.setDocumentNumber(invoice.path("fullDocumentNumber").asText());}
    sale.setFiscalStatus(state.equals("VOIDED")?FiscalStatus.ANNULLED:state.equals("VOID_PENDING")?FiscalStatus.VOID_PENDING:invoice.path("simulated").asBoolean()?FiscalStatus.NOT_APPLICABLE:Set.of("ACCEPTED","ACCEPTED_WITH_OBSERVATIONS").contains(state)?FiscalStatus.EMITTED:state.equals("REJECTED")?FiscalStatus.REJECTED:FiscalStatus.PENDING_BILLING);sales.save(sale);
   });
  }
  return response;
 }
 public JsonNode issueConfirmed(UUID id,String authorization){
  var info=tx.execute(t->{var sale=sales.findWithItemsById(id).orElseThrow();return new Object[]{sale.getDocumentType().name(),sale.getCustomer().getId()};});
  return emit(id,(String)info[0],(UUID)info[1],authorization,true);
 }
 public JsonNode convert(UUID id,String type,UUID customerId,String authorization){return emit(id,type,customerId,authorization,false);}
 private JsonNode emit(UUID id,String type,UUID customerId,String authorization,boolean direct){
  if(!Set.of("FACTURA","BOLETA").contains(type))throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_FISCAL_TYPE","Selecciona factura o boleta");
  Map<String,Object> payload=tx.execute(status->{
   var sale=sales.findWithItemsById(id).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"SALE_NOT_FOUND","Venta no encontrada"));
   if(!authorization.startsWith("Service "))security.enforceSaleAccess(sale);
   if(sale.getCommercialStatus()!=CommercialStatus.CONFIRMED || (direct?!sale.getDocumentType().name().equals(type):sale.getDocumentType()!=SaleDocumentType.NOTA_DE_VENTA))throw new ApiException(HttpStatus.CONFLICT,"SALE_NOT_CONVERTIBLE","Se requiere una nota de venta confirmada");
   if(cancellations!=null&&cancellations.existsBySaleIdAndStateNot(id,SaleCancellation.State.COMPLETED))throw new ApiException(HttpStatus.CONFLICT,"SALE_CANCELLATION_PENDING","La venta tiene una cancelación en curso; no puede emitirse otro comprobante.");
   var customer=customers.findById(customerId).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"CUSTOMER_NOT_FOUND","Cliente no encontrado"));
   if(!direct&&(!customer.isEnabled()||customer.isDeleted()))throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,"CUSTOMER_INACTIVE","Cliente inactivo");
   var buyer=new HashMap<String,Object>();buyer.put("documentType",customer.getDocumentType().name());buyer.put("documentNumber",customer.getDocumentNumber());buyer.put("name",customer.getName());buyer.put("address",customer.getAddress());buyer.put("email",customer.getEmail());
   if(direct){buyer.put("documentType",sale.getCustomerDocTypeSnapshot());buyer.put("documentNumber",sale.getCustomerDocNumSnapshot());buyer.put("name",sale.getCustomerNameSnapshot());buyer.put("address",sale.getCustomerAddressSnapshot());buyer.put("email",sale.getCustomerEmailSnapshot());}
   var lines=new ArrayList<Map<String,Object>>();
   BigDecimal before=sale.getItems().stream().map(i->i.getTotal()).reduce(BigDecimal.ZERO,BigDecimal::add);
   BigDecimal remaining=before.subtract(sale.getTotal());
   if(remaining.signum()<0||before.signum()<=0)throw new ApiException(HttpStatus.CONFLICT,"FISCAL_TOTAL_MISMATCH","Importes comerciales inconsistentes");
   BigDecimal remainingBase=before;
   for(int n=0;n<sale.getItems().size();n++){
    var item=sale.getItems().get(n);
    BigDecimal share=n==sale.getItems().size()-1?remaining:remaining.multiply(item.getTotal()).divide(remainingBase,2,RoundingMode.HALF_UP).min(item.getTotal()).min(remaining);
    remaining=remaining.subtract(share);remainingBase=remainingBase.subtract(item.getTotal());
    var line=new HashMap<String,Object>();line.put("productId",item.getProductId());line.put("variantId",item.getVariantId());line.put("sku",item.getSkuSnapshot());line.put("description",item.getProductNameSnapshot());line.put("unitCode","NIU");line.put("quantity",item.getQuantity());line.put("unitPrice",item.getUnitPrice());line.put("discountAmount",item.getDiscountAmount().add(share));line.put("lineTotal",item.getTotal().subtract(share));line.put("taxAffectionCode","10");lines.add(line);
   }
   var request=new HashMap<String,Object>();request.put("saleId",id);request.put("branchId",sale.getBranchId());request.put("documentType",type);request.put("originSaleDocumentNumber",direct?null:sale.getDocumentNumber());request.put("currencyCode","PEN");request.put("operationTypeCode","0101");request.put("pricesIncludeIgv",true);request.put("paymentCondition","CONTADO");request.put("customer",buyer);request.put("items",lines);if(direct && sale.getSeriesCode()!=null)request.put("seriesCode",sale.getSeriesCode());request.put("expectedTotal",sale.getTotal());request.put("asyncDispatch",true);
   if(sale.getFiscalStatus()==FiscalStatus.NOT_APPLICABLE){sale.setFiscalStatus(FiscalStatus.PENDING_BILLING);sales.saveAndFlush(sale);}
   return request;
  });
  JsonNode result;
  try{result=client.post().uri("/api/v1/invoices/emit").header(authorization.startsWith("Service ")?"X-Service-Token":"Authorization",authorization.startsWith("Service ")?authorization.substring(8):authorization).header("Idempotency-Key",(direct?"sale-":"convert-")+id).body(payload).retrieve().body(JsonNode.class);}
  catch(org.springframework.web.client.RestClientResponseException ex){
   String code="BILLING_ERROR",message="Facturación rechazó la solicitud. Revisa Empresa, serie y datos fiscales.";
   try{var problem=new com.fasterxml.jackson.databind.ObjectMapper().readTree(ex.getResponseBodyAsString());
    String upstream=problem.path("code").asText(problem.path("errorCode").asText());
    // Only documented business errors are shown; never relay arbitrary upstream bodies.
    var messages=Map.ofEntries(
     Map.entry("SALE_ALREADY_HAS_ACTIVE_INVOICE","Esta venta ya tiene un comprobante fiscal. Actualiza el historial y consulta Comprobantes."),
     Map.entry("IDEMPOTENCY_KEY_CONFLICT","Esta conversión ya fue solicitada con otros datos. Consulta el comprobante existente antes de reintentar."),
     Map.entry("COMPANY_ELECTRONIC_DISABLED","Activa la facturación electrónica en Empresa."),
     Map.entry("BRANCH_BILLING_DISABLED","La sucursal no tiene habilitada la facturación electrónica."),
     Map.entry("SUNAT_CONFIG_DISABLED","Activa la configuración SUNAT de Empresa."),
     Map.entry("ACTIVE_CERTIFICATE_REQUIRED","Guarda un certificado activo para emitir en modo real."),
     Map.entry("SOL_CREDENTIALS_REQUIRED","Configura el usuario y la clave SOL."),
     Map.entry("NO_ACTIVE_FISCAL_SERIES","Crea o activa una serie fiscal del comprobante en el ambiente seleccionado."),
     Map.entry("AMBIGUOUS_ACTIVE_SERIES","Marca una serie fiscal como predeterminada para este comprobante y ambiente."),
     Map.entry("FISCAL_SERIES_NOT_FOUND","No hay una serie activa para este tipo de comprobante y ambiente."),
     Map.entry("INVALID_DNI","El cliente debe tener un DNI de 8 dígitos."),
     Map.entry("INVALID_RUC","El cliente debe tener un RUC de 11 dígitos."),
     Map.entry("RUC_REQUIRED_FOR_FACTURA","Selecciona un cliente con RUC para emitir una factura."),
     Map.entry("ADDRESS_REQUIRED_FOR_FACTURA","Completa la dirección fiscal del cliente."),
     Map.entry("CUSTOMER_DOCUMENT_REQUIRED_OVER_700","Completa el documento del cliente para una boleta mayor a S/ 700."));
    if(messages.containsKey(upstream)){code=upstream;message=messages.get(upstream);}
   }catch(java.io.IOException ignored){}
   if(ex.getStatusCode().value()==403){code="BILLING_ACCESS_DENIED";message="Tu cuenta no tiene permiso de emisión de comprobantes electrónicos.";}
   throw new ApiException(HttpStatus.valueOf(ex.getStatusCode().value()),code,message+" La venta se conserva; no se descontó stock nuevamente.");
  }
  catch(org.springframework.web.client.ResourceAccessException ex){throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"BILLING_RESULT_PENDING","Facturación no respondió; consulta el comprobante antes de reintentar. La venta se conserva.");}
  if(result==null)throw new ApiException(HttpStatus.BAD_GATEWAY,"BILLING_INVALID_RESPONSE","Facturación devolvió una respuesta vacía");
  JsonNode emitted=result;
  tx.executeWithoutResult(status->{var sale=sales.findById(id).orElseThrow();if(direct && !emitted.path("fullDocumentNumber").asText().isBlank()){sale.setDocumentNumber(emitted.path("fullDocumentNumber").asText());}if(sale.getFiscalStatus()!=FiscalStatus.EMITTED && sale.getFiscalStatus()!=FiscalStatus.REJECTED){sale.setFiscalStatus(FiscalStatus.PENDING_BILLING);sales.save(sale);}});
  return result;
 }
}
