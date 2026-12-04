"use client";
import {salesRequest,openPdf} from "./api";import {usesFiscalPdf} from "./history-filters";import {restoreSession,sessionGeneration} from "@/features/auth/session-client";import type {RemoteSale} from "./contracts";
export function openHistorySalePdf(sale:RemoteSale,ticket=false,download=false){return openPdf(async()=>{
 if(!usesFiscalPdf(sale))return salesRequest<Blob>("sales/"+sale.id+"/documents/pdf?format="+(ticket?"TICKET_80":"A4"));
 const page=await salesRequest<{content:{id:string;fullDocumentNumber:string}[]}>("sales/"+sale.id+"/fiscal-status");const invoice=page.content.find(i=>i.fullDocumentNumber===sale.documentNumber)??page.content[0];if(!invoice)throw Error("El comprobante fiscal todavía no está disponible. Actualiza el historial en unos segundos.");
 const path="/api/billing/invoices/"+invoice.id+"/"+(ticket?"ticket":"pdf");const generation=sessionGeneration();let response=await fetch(path,{cache:"no-store"});if(response.status===401){await restoreSession(generation);response=await fetch(path,{cache:"no-store"});}if(!response.ok){const problem=await response.json().catch(()=>({}));throw Error(problem.detail??"No se pudo abrir el comprobante fiscal.");}return response.blob();
 },download,ticket,(ticket?"ticket-":"comprobante-")+(sale.documentNumber??sale.orderNumber)+".pdf");}
