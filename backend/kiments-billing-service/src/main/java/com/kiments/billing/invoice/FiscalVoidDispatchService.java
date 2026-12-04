package com.kiments.billing.invoice;

import com.kiments.billing.crypto.*;
import com.kiments.billing.sunat.client.*;
import com.kiments.billing.sunat.config.*;
import org.springframework.stereotype.Service;
import java.util.UUID;

/** No database transaction is held during SOAP. Never resend a summary after an uncertain send. */
@Service
public class FiscalVoidDispatchService {
    public static class AttentionRequired extends RuntimeException { public AttentionRequired(String message){super(message);} }
    private final DailySummaryRepository summaries;private final VoidCommunicationRepository voids;
    private final DailySummaryTxService summaryTx;private final VoidCommunicationTxService voidTx;
    private final SunatConfigService configs;private final SecretEncryptionService crypto;private final StorageService storage;private final SunatGatewayPort gateway;
    private final org.springframework.transaction.support.TransactionTemplate tx;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager em;
    public FiscalVoidDispatchService(DailySummaryRepository s,VoidCommunicationRepository v,DailySummaryTxService st,VoidCommunicationTxService vt,SunatConfigService c,SecretEncryptionService e,StorageService storage,SunatGatewayPort g,org.springframework.transaction.PlatformTransactionManager tm){tx=new org.springframework.transaction.support.TransactionTemplate(tm);summaries=s;voids=v;summaryTx=st;voidTx=vt;configs=c;crypto=e;this.storage=storage;gateway=g;}
    public boolean dispatch(UUID id,boolean summary){
        var rc=summary?summaries.findDetailedById(id).orElseThrow():null;
        var ra=!summary?voids.findDetailedById(id).orElseThrow():null;
        SummaryStatus state=summary?rc.getStatus():ra.getStatus();
        String ticket=summary?rc.getSunatTicket():ra.getSunatTicket();
        if(state==SummaryStatus.ACCEPTED||state==SummaryStatus.REJECTED||ticket!=null)return true;
        if(state==SummaryStatus.UNKNOWN)throw new AttentionRequired("Envío fiscal incierto sin ticket: requiere conciliación manual, no se reenvía automáticamente.");
        var company=summary?rc.getCompany():ra.getCompany();
        var environment=summary?rc.getEnvironment():ra.getEnvironment();
        var mode=summary?rc.getIntegrationMode():ra.getIntegrationMode();
        var cfg=configs.requireActiveSunatConfig(company);
        if(cfg.getEnvironment()!=environment)throw new AttentionRequired("El ambiente de la configuración no coincide con el documento.");
        SunatDispatchResult result;
        if(mode==IntegrationMode.SIMULADO)result=new SunatDispatchResult.SimulatedAccepted("Baja simulada localmente");
        else {
            if(cfg.getSolUser()==null||cfg.getSolPasswordEncrypted()==null)throw new AttentionRequired("Faltan credenciales SOL.");
            String code=summary?rc.getSummaryCode():ra.getVoidCode();
            String key=summary?rc.getZipStorageKey():ra.getZipStorageKey();
            var request=new SunatGatewayPort.DispatchRequest(company.getRuc()+"-"+code+".zip",storage.read(key),configs.resolveBillUrlForEnvironment(environment),company.getRuc(),cfg.getSolUser(),crypto.decrypt(cfg.getSolPasswordEncrypted()));
            if(!phase(id,summary,true))throw new AttentionRequired("La operación ya fue iniciada; no se repetirá el envío.");
            result=gateway.sendSummary(request);
        }
        if(result instanceof SunatDispatchResult.PreTransmissionFailure || result instanceof SunatDispatchResult.ProviderTransientFailure){phase(id,summary,false);return false;}
        if(result instanceof SunatDispatchResult.ConfigurationFailure failure)throw new AttentionRequired("Configuración SUNAT: "+failure.errorCode());
        if(summary)summaryTx.applySummaryOutcome(id,result,"fiscal-void-worker");else voidTx.applyVoidOutcome(id,result,"fiscal-void-worker");
        if(result instanceof SunatDispatchResult.UncertainTransport)throw new AttentionRequired("No se recibió ticket: consultar SUNAT antes de reenviar la baja.");
        return true;
    }
    private boolean phase(UUID id,boolean summary,boolean starting){return Boolean.TRUE.equals(tx.execute(t->{
        if(summary){var op=em.find(DailySummary.class,id,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);if(starting&&op.getStatus()!=SummaryStatus.PROCESSING)return false;op.setStatus(starting?SummaryStatus.UNKNOWN:SummaryStatus.PROCESSING);}
        else {var op=em.find(VoidCommunication.class,id,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);if(starting&&op.getStatus()!=SummaryStatus.PROCESSING)return false;op.setStatus(starting?SummaryStatus.UNKNOWN:SummaryStatus.PROCESSING);}
        return true;
    }));}

}
