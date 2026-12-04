package com.kiments.billing.worker;
import com.kiments.billing.invoice.InvoiceRepository;
import com.kiments.billing.security.BranchSecurityService;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.time.Instant;
import java.util.*;
@RestController
public class RecoveryController {
 private final OutboxJobRepository jobs;
 @org.springframework.beans.factory.annotation.Autowired private com.kiments.billing.common.AuditService audit;
 @org.springframework.beans.factory.annotation.Autowired private OutboxTxService tx; private final InvoiceRepository invoices; private final BranchSecurityService branches;
 public RecoveryController(OutboxJobRepository j,InvoiceRepository i,BranchSecurityService b){jobs=j;invoices=i;branches=b;}
 @PostMapping("/api/v1/invoices/{id}/recovery/{jobId}/reactivate")
 @PreAuthorize("hasRole('ADMIN') and hasAuthority('SUNAT_CONFIG_MANAGE')")
 public void reactivate(@PathVariable UUID id,@PathVariable UUID jobId){
  var invoice=invoices.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  branches.enforceBranchAccess(invoice.getBranchId());
  var job=jobs.findById(jobId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  if(!id.equals(job.getAggregateId()))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  tx.reactivate(jobId);
  audit.log("OutboxJob",jobId,"REACTIVATE",branches.getCurrentUser().userId().toString(),"Reactivación administrativa de recuperación");
 }
 public record Recovery(UUID jobId,String type,String status,String phase,int attempts,boolean requiresAttention,Instant createdAt,Instant deadlineAt,String alertLevel,Instant nextActionAt){}
 @GetMapping("/api/v1/invoices/{id}/recovery") @PreAuthorize("hasAuthority('INVOICE_READ')")
 public List<Recovery> get(@PathVariable UUID id){
  var invoice=invoices.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  branches.enforceBranchAccess(invoice.getBranchId());
  return jobs.findByAggregateIdOrderByCreatedAtDesc(id).stream().map(j->new Recovery(j.getId(),j.getJobType(),j.getStatus().name(),j.getRecoveryPhase(),j.getAttempts(),j.isRequiresAttention(),j.getCreatedAt(),j.getDeadlineAt(),j.getAlertLevel(),j.getStatus()==OutboxJob.Status.PENDING?j.getNextRunAt():null)).toList();
 }
}
