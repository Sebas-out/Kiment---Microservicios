package com.kiments.billing.worker;
import com.kiments.billing.config.BillingProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
@Service
public class SunatCircuitService {
 private final SunatCircuitRepository repository; private final BillingProperties properties; private final Clock clock;
 public SunatCircuitService(SunatCircuitRepository r,BillingProperties p,Clock c){repository=r;properties=p;clock=c;}
 @Transactional public boolean permit(String key){
  var row=repository.lock(key).orElse(null); if(row==null)return true;
  var now=clock.instant();
  if("CLOSED".equals(row.state))return true;
  if(row.nextProbeAt!=null && now.isBefore(row.nextProbeAt))return false;
  row.state="HALF_OPEN";row.nextProbeAt=now.plusSeconds(120);row.updatedAt=now;return true;
 }
 @Transactional public void result(String key,boolean failed){
  var row=repository.lock(key).orElseGet(()->new SunatCircuit(key,key.split(":")[0],key.split(":")[1]));
  var now=clock.instant(); var cfg=properties.worker();
  if(failed){row.halfOpenSuccesses=0;row.consecutiveFailures++;if(row.consecutiveFailures>=(cfg==null?5:cfg.effectiveCircuitFailureThreshold()) || !"CLOSED".equals(row.state)){
   row.state="OPEN";row.openedAt=now;row.nextProbeAt=now.plusSeconds(cfg==null?300:cfg.circuitOpenSeconds()>0?cfg.circuitOpenSeconds():300);
  }}else{
   if("HALF_OPEN".equals(row.state) && ++row.halfOpenSuccesses < (cfg==null?2:cfg.effectiveCircuitHalfOpenSuccessThreshold())) row.nextProbeAt=now;
   else{row.consecutiveFailures=0;row.state="CLOSED";row.nextProbeAt=null;row.halfOpenSuccesses=0;}
  }
  row.updatedAt=now;repository.saveAndFlush(row);
 }
}
