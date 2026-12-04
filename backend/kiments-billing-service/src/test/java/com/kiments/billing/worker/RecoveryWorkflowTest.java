package com.kiments.billing.worker;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import java.time.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest @ActiveProfiles("test")
class RecoveryWorkflowTest {
 @Autowired SunatCircuitService circuit;
 @Autowired SunatCircuitRepository circuits;
 @Autowired OutboxJobRepository jobs;
 @Autowired OutboxTxService tx;
 @Test void circuitPersistsAndLimitsHalfOpenProbes(){
  String key="BETA:CONSULT";circuits.deleteAll();
  for(int n=0;n<5;n++)circuit.result(key,true);
  assertFalse(circuit.permit(key));
  var row=circuits.findById(key).orElseThrow();row.nextProbeAt=Instant.EPOCH;circuits.saveAndFlush(row);
  assertTrue(circuit.permit(key));assertFalse(circuit.permit(key));
  circuit.result(key,false);assertTrue(circuit.permit(key));circuit.result(key,false);
  assertEquals("CLOSED",circuits.findById(key).orElseThrow().state);
 }
 @Test void pausedJobsRequireExplicitReactivationAndAreNotLost(){
  var job=new OutboxJob(UUID.randomUUID(),"POLL_SUMMARY_TICKET","SUMMARY",UUID.randomUUID(),null,6,Instant.now());
  job.setStatus(OutboxJob.Status.PAUSED_ATTENTION);jobs.saveAndFlush(job);
  tx.reactivate(job.getId());
  var saved=jobs.findById(job.getId()).orElseThrow();
  assertEquals(OutboxJob.Status.PENDING,saved.getStatus());assertTrue(saved.isRequiresAttention());
  assertEquals("RECONCILE_ONLY",saved.getRecoveryPhase());
  assertThrows(org.springframework.web.server.ResponseStatusException.class,()->tx.reactivate(job.getId()));
 }
}
