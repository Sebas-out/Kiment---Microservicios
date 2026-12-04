package com.kiments.salescustomers.sales.service;
import com.fasterxml.jackson.databind.*;
import com.kiments.salescustomers.config.BillingClientProperties;
import com.kiments.salescustomers.exception.ApiException;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.*;
import java.util.*;

@Component
public class FiscalCancellationClient {
 private final RestClient client;private final ObjectMapper mapper;
 public FiscalCancellationClient(BillingClientProperties config,ObjectMapper mapper){var factory=new SimpleClientHttpRequestFactory();factory.setConnectTimeout(config.getConnectTimeout());factory.setReadTimeout(config.getReadTimeout());client=RestClient.builder().baseUrl(config.getBaseUri()).requestFactory(factory).build();this.mapper=mapper;}
 public JsonNode invoice(UUID id,String auth){return call("/api/v1/invoices/"+id,null,auth);}
 public JsonNode state(UUID id,String auth){return call("/api/v1/invoices/"+id+"/void-status",null,auth);}
 public JsonNode request(UUID id,String reason,boolean notDelivered,String auth){return call("/api/v1/invoices/"+id+"/void",Map.of("reason",reason,"notDelivered",notDelivered),auth);}
 public void requireNoReplacement(UUID sale,UUID invoice,String auth){var page=call("/api/v1/invoices?saleId="+sale+"&size=100",null,auth);if(page.path("totalElements").asInt()>100)throw new ApiException(HttpStatus.CONFLICT,"FISCAL_HISTORY_TOO_LARGE","Revisa el historial fiscal antes de devolver inventario.");for(var item:page.path("content")){String status=item.path("status").asText();if(!invoice.toString().equals(item.path("id").asText())&&!Set.of("VOIDED","REJECTED").contains(status))throw new ApiException(HttpStatus.CONFLICT,"ACTIVE_REPLACEMENT_EXISTS","La venta tiene otro comprobante fiscal vigente o pendiente. No se devolverá stock.");}}
 private JsonNode call(String path,Map<String,Object> body,String auth){
  try {var spec=body==null?client.get().uri(path):client.post().uri(path).body(body);JsonNode response=spec.header("Authorization",auth).retrieve().body(JsonNode.class);if(response==null)throw new ApiException(HttpStatus.BAD_GATEWAY,"BILLING_INVALID_RESPONSE","Facturación devolvió una respuesta vacía.");return response;}
  catch(RestClientResponseException e){String code="BILLING_ERROR",message="No se pudo completar la operación fiscal.";try{var error=mapper.readTree(e.getResponseBodyAsString());code=error.path("code").asText(code);message=error.path("detail").asText(message);}catch(Exception ignored){}throw new ApiException(HttpStatus.valueOf(e.getStatusCode().value()),code,message);}
  catch(ResourceAccessException e){throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"BILLING_RESULT_PENDING","Facturación no respondió. La cancelación permanece pendiente; consulta su estado antes de repetir.");}
 }
}
