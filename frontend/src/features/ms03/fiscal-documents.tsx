"use client";
import {useEffect,useState} from "react";
import {salesRequest} from "./api";
import {billingRequest} from "@/features/company/store";
type Invoice={id:string;fullDocumentNumber:string;status:string;simulated:boolean;environment:string;sunatDescription:string};
export function FiscalDocuments({saleId}:{saleId:string}){
 const [invoice,setInvoice]=useState<Invoice>();const [error,setError]=useState("");
 useEffect(()=>{let active=true;let timer:ReturnType<typeof setTimeout>;async function load(){try{const page=await salesRequest<{content:Invoice[]}>("sales/"+saleId+"/fiscal-status");if(!active)return;const row=page.content?.[0];setInvoice(row);setError("");if(row&&!["ACCEPTED","ACCEPTED_WITH_OBSERVATIONS","REJECTED","VOIDED"].includes(row.status))timer=setTimeout(load,10000);}catch(e){if(active)setError((e as Error).message);}}void load();return()=>{active=false;clearTimeout(timer);};},[saleId]);
 if(!invoice)return error?<p className="sh-alert">Facturación: {error}</p>:null;
 return <section className="sh-detail"><h3>Comprobante electrónico {invoice.fullDocumentNumber}</h3><p>{invoice.environment} · {invoice.simulated?"SIMULADO":invoice.status}</p><p>{invoice.sunatDescription}</p><div className="sh-detail-actions">{["pdf","ticket","xml","cdr"].map(kind=><a className="sh-blue-text" key={kind} href={"/api/billing/invoices/"+invoice.id+"/"+kind} target="_blank" rel="noopener noreferrer">Ver {kind.toUpperCase()}</a>)}</div></section>;
}
