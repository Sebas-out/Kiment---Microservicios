package com.kiments.billing.worker;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.kiments.billing.config.BillingProperties;
import java.time.*;
class RecoveryPolicyTest {
 @Test void retainsPendingAfter24HoursAndEscalatesAfterRecoveryWindow(){
  var now=Instant.parse("2026-12-02T12:00:00Z");
  var policy=new RecoveryPolicyCalculator(mock(BillingProperties.class),Clock.fixed(now,ZoneOffset.UTC));
  var next=policy.computeNextSchedule(20,1,now.minus(Duration.ofHours(24)),null,false);
  assertEquals(RecoveryPolicyCalculator.RecoveryPhase.SPACED,next.phase());
  assertFalse(next.exceededMaxRecoveryWindow());assertTrue(next.requiresAttention());
  assertTrue(next.nextRunAt().isAfter(now.plusSeconds(3599)));
  var old=policy.computeNextSchedule(200,1,now.minus(Duration.ofDays(8)),null,true);
  assertTrue(old.exceededMaxRecoveryWindow());assertTrue(old.requiresAttention());
  assertEquals(RecoveryPolicyCalculator.RecoveryPhase.RECONCILE_ONLY,old.phase());
 }
}
