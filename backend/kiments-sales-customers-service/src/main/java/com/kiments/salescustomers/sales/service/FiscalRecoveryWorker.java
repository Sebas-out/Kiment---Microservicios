package com.kiments.salescustomers.sales.service;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
@Component
public class FiscalRecoveryWorker {
 private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(FiscalRecoveryWorker.class);
 private final SaleRepository sales;private final FiscalConversionService fiscal;private final String token;private final com.kiments.salescustomers.config.BillingClientProperties config;
 public FiscalRecoveryWorker(SaleRepository s,FiscalConversionService f,@Value("${INTERNAL_SERVICE_TOKEN:}") String token,com.kiments.salescustomers.config.BillingClientProperties config){sales=s;fiscal=f;this.token=token;this.config=config;}
 @Scheduled(fixedDelayString="${app.billing.recovery-delay-ms:60000}") public void recover(){
  if(token.isBlank()||!config.isEnabled())return;
  for(var id:sales.pendingFiscal(PageRequest.of(0,10)))try{fiscal.issueConfirmed(id,"Service "+token);fiscal.status(id,"Service "+token,true);}catch(RuntimeException error){log.warn("Recuperación fiscal pendiente para venta {}",id);}
 }
}
