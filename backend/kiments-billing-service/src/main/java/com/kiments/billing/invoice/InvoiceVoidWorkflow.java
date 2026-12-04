package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.security.*;
import com.kiments.billing.worker.*;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.time.Instant;
import java.util.UUID;

/** Persist preparation + dispatch job atomically; repeated requests never issue a second fiscal operation. */
@Service
public class InvoiceVoidWorkflow {
    private final com.kiments.billing.crypto.StorageService storage;
    private final InvoiceRepository invoices;private final InvoiceMapper mapper;private final BranchSecurityService security;
    private final VoidCommunicationTxService voids;private final DailySummaryTxService summaries;private final OutboxJobRepository jobs;private final TransactionTemplate tx;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;
    public InvoiceVoidWorkflow(InvoiceRepository i,InvoiceMapper m,BranchSecurityService s,VoidCommunicationTxService v,DailySummaryTxService d,OutboxJobRepository j,PlatformTransactionManager tm,com.kiments.billing.crypto.StorageService storage){this.storage=storage;invoices=i;mapper=m;security=s;voids=v;summaries=d;jobs=j;tx=new TransactionTemplate(tm);}
    public InvoiceDtos.InvoiceResponse request(UUID id,String reason,boolean notDelivered,CurrentUser user){
        if(reason==null||reason.isBlank()||reason.length()>200)throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_VOID_REASON","Indica un motivo de hasta 200 caracteres.");
        return tx.execute(t->{
            Invoice invoice=invoices.findLockedById(id).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"INVOICE_NOT_FOUND","Comprobante no encontrado"));
            security.enforceBranchAccess(invoice.getBranchId());
            if(invoice.getStatus()==InvoiceStatus.VOIDED||invoice.getStatus()==InvoiceStatus.VOID_PENDING)return mapper.toResponse(invoice);
            if(!notDelivered)throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,"CREDIT_NOTE_REQUIRED","La baja requiere confirmar que el comprobante no fue otorgado al cliente; para otro caso corresponde evaluar una nota de crédito.");
            if(!invoice.getCompany().getRuc().equals(invoice.getIssuerRuc()))throw new ApiException(HttpStatus.CONFLICT,"ISSUER_CHANGED","El RUC actual no coincide con el emisor original.");
            entityManager.lock(invoice.getCompany(),jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
            UUID operation;String kind;
            if(invoice.getDocumentType()==InvoiceType.BOLETA){operation=summaries.prepareBoletaVoid(id,reason,user).summaryId();kind="SUMMARY";}
            else {operation=voids.prepareVoid(id,reason,user).voidId();kind="VOID";}
            jobs.save(new OutboxJob(UUID.randomUUID(),"SEND_FISCAL_"+kind,kind,operation,"{}",6,Instant.now()));
            return mapper.toResponse(invoice);
        });
    }
    public record VoidState(UUID invoiceId,String invoiceStatus,UUID operationId,String operationStatus,String description,boolean requiresAttention,String operationCode,String ticket,String responseCode,boolean hasCdr,boolean simulated){}
    public VoidState status(UUID id){return tx.execute(t->{
        Invoice invoice=invoices.findById(id).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"INVOICE_NOT_FOUND","Comprobante no encontrado"));security.enforceBranchAccess(invoice.getBranchId());
        if(invoice.getDocumentType()==InvoiceType.BOLETA && invoice.getSummaryId()!=null){
            var summary=entityManager.find(DailySummary.class,invoice.getSummaryId());
            if(summary!=null && summary.getItems().stream().anyMatch(item->item.getInvoice().getId().equals(id)&&"3".equals(item.getStatusCode())))return new VoidState(id,invoice.getStatus().name(),summary.getId(),summary.getStatus().name(),summary.getSunatDescription(),requiresAttention(summary.getId()),summary.getSummaryCode(),summary.getSunatTicket(),summary.getSunatResponseCode(),summary.getCdrStorageKey()!=null&&summary.getIntegrationMode()!=com.kiments.billing.sunat.config.IntegrationMode.SIMULADO,summary.getIntegrationMode()==com.kiments.billing.sunat.config.IntegrationMode.SIMULADO);
        }
        if(invoice.getVoidId()!=null){var operation=entityManager.find(VoidCommunication.class,invoice.getVoidId());if(operation!=null)return new VoidState(id,invoice.getStatus().name(),operation.getId(),operation.getStatus().name(),operation.getSunatDescription(),requiresAttention(operation.getId()),operation.getVoidCode(),operation.getSunatTicket(),operation.getSunatResponseCode(),operation.getCdrStorageKey()!=null&&operation.getIntegrationMode()!=com.kiments.billing.sunat.config.IntegrationMode.SIMULADO,operation.getIntegrationMode()==com.kiments.billing.sunat.config.IntegrationMode.SIMULADO);}
        return new VoidState(id,invoice.getStatus().name(),null,"NONE",null,false,null,null,null,false,invoice.getIntegrationMode()==com.kiments.billing.sunat.config.IntegrationMode.SIMULADO);
    });}

    public InvoiceQueryService.ArtifactContent cdr(UUID id){return tx.execute(t->{
        var result=status(id);
        if(!result.hasCdr())throw new ApiException(HttpStatus.NOT_FOUND,"VOID_CDR_NOT_AVAILABLE",result.simulated()?"Una baja simulada no posee CDR de SUNAT.":"El CDR de la baja todavía no está disponible.");
        var invoice=invoices.findById(id).orElseThrow();
        String key=invoice.getDocumentType()==InvoiceType.BOLETA?entityManager.find(DailySummary.class,result.operationId()).getCdrStorageKey():entityManager.find(VoidCommunication.class,result.operationId()).getCdrStorageKey();
        return new InvoiceQueryService.ArtifactContent("R-"+invoice.getIssuerRuc()+"-"+result.operationCode()+".zip",storage.read(key));
    });}

    private boolean requiresAttention(UUID operation){return jobs.findByAggregateIdOrderByCreatedAtDesc(operation).stream().anyMatch(job->job.getStatus()==OutboxJob.Status.FAILED_PERMANENT||job.getStatus()==OutboxJob.Status.PAUSED_ATTENTION);}

}
