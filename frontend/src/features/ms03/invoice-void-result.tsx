"use client";
import {useEffect,useState} from "react";
import {Download,RefreshCw,ShieldCheck} from "lucide-react";
import {billingRequest} from "@/features/company/store";
import {voidResultLabel,type VoidResult} from "./void-result";
export function InvoiceVoidResult({invoiceId,showEmpty=false}:{invoiceId:string;showEmpty?:boolean}){
 const [result,setResult]=useState<VoidResult>();const [error,setError]=useState("");const [loading,setLoading]=useState(true);const [revision,setRevision]=useState(0);
 useEffect(()=>{let active=true;let timer:ReturnType<typeof setTimeout>;let polls=0;
  async function load(){try{const value=await billingRequest<VoidResult>("invoices/"+invoiceId+"/void-status");if(!active)return;setResult(value);setError("");if(!["NONE","ACCEPTED","REJECTED"].includes(value.operationStatus)&&!value.requiresAttention&&++polls<24)timer=setTimeout(()=>void load(),5000);}catch(e){if(active)setError((e as Error).message);}finally{if(active)setLoading(false);}}
  timer=setTimeout(()=>{setResult(undefined);setLoading(true);void load();},0);return()=>{active=false;clearTimeout(timer);};
 },[invoiceId,revision]);
 if(!showEmpty&&result?.operationStatus==="NONE"&&!error)return null;
 const presentation=result?voidResultLabel(result):{label:loading?"Consultando respuesta…":"Respuesta no disponible",tone:"neutral"};
 return <section className="iv-void-result" data-tone={presentation.tone} aria-label="Respuesta de SUNAT a la baja"><header><div><span className="iv-void-result-title"><ShieldCheck size={16}/>Respuesta de la baja</span><strong role="status">{presentation.label}</strong></div><button type="button" className="iv-button" disabled={loading} aria-label="Actualizar respuesta de baja" onClick={()=>setRevision(n=>n+1)}><RefreshCw size={14} className={loading?"iv-spin":""}/></button></header>{error?<p className="iv-error" role="alert">{error}</p>:result&&<>{result.operationStatus==="NONE"?<p>No hay una solicitud de baja registrada para este comprobante.</p>:<><dl><div><dt>Operación fiscal</dt><dd>{result.operationCode||"—"}</dd></div><div><dt>Código de respuesta</dt><dd>{result.responseCode??"Pendiente"}</dd></div>{result.ticket&&<div><dt>Ticket SUNAT</dt><dd>{result.ticket}</dd></div>}</dl><p className="iv-void-message">{result.simulated?"Operación simulada localmente; no existe un CDR de SUNAT.":result.description||"La solicitud está registrada. Aún no hay una respuesta definitiva de SUNAT."}</p>{result.hasCdr&&!result.simulated?<a className="iv-button iv-void-download" href={"/api/billing/invoices/"+invoiceId+"/void-cdr"} download><Download size={15}/>Descargar CDR de baja</a>:!result.simulated&&<small>El CDR de baja estará disponible cuando se reciba y guarde la respuesta de SUNAT.</small>}</>}</>}</section>;
}
