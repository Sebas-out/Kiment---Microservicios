package com.kiments.salescustomers.documents.service;
import com.fasterxml.jackson.databind.JsonNode;
import com.kiments.salescustomers.config.BillingClientProperties;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Read branding with the caller's JWT. This client is invoked before opening the PDF database transaction. */
@Component
public class DocumentBrandingClient {
 private final RestClient client;private final BillingClientProperties properties;
 public DocumentBrandingClient(BillingClientProperties properties){this.properties=properties;var factory=new SimpleClientHttpRequestFactory();factory.setConnectTimeout(properties.getConnectTimeout());factory.setReadTimeout(properties.getReadTimeout());client=RestClient.builder().baseUrl(properties.getBaseUri()).requestFactory(factory).build();}
 public DocumentBranding load(String authorization){
  if(!properties.isEnabled()||authorization==null||authorization.isBlank())return DocumentBranding.fallback();
  try{
   var company=client.get().uri("/api/v1/branding").header("Authorization",authorization).retrieve().body(JsonNode.class);
   if(company==null)return DocumentBranding.fallback();
   byte[] logo=null;if(company.path("hasLogo").asBoolean())try{logo=client.get().uri("/api/v1/branding/logo").header("Authorization",authorization).retrieve().body(byte[].class);}catch(org.springframework.web.client.RestClientException ignored){}
   return new DocumentBranding(company.path("name").asText("KIMENTS POS"),company.path("ruc").asText(""),logo,company.path("address").asText(""),company.path("phone").asText(""),company.path("email").asText(""));
  }catch(org.springframework.web.client.RestClientException ignored){return DocumentBranding.fallback();}
 }
}
