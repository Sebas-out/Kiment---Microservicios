"use client";
import {useState} from "react";
import Link from "next/link";
import {Pencil,ArrowRightLeft,Info} from "lucide-react";
import {Modal,Picker,CustomerForm} from "@/features/sales/controls";
import {BackendCustomerPicker,saveCustomer} from "./customers";
import {customerModel,orderLabel,type RemoteCustomer,type RemoteSale} from "./contracts";
import type {Customer} from "@/features/sales/model";
import {salesRequest,useRemote} from "./api";
// Contract at the UI boundary. Connect onConvert once Billing publishes its API.
export type FiscalConversionInput={saleId:string;documentType:"BOLETA"|"FACTURA";customerId:string};
type FiscalSeries={documentType:"BOLETA"|"FACTURA";seriesCode:string;lastNumber:number};
export function FiscalConversion({sale,onClose,canEditCustomer=false,onConvert,series=[]}:{sale:RemoteSale;onClose:()=>void;canEditCustomer?:boolean;onConvert?:(input:FiscalConversionInput)=>Promise<void>;series?:FiscalSeries[]}){
 const [type,setType]=useState<"BOLETA"|"FACTURA">("BOLETA");const [chosenCustomer,setCustomer]=useState<Customer>();const [editing,setEditing]=useState<RemoteCustomer>();const [busy,setBusy]=useState(false);const [error,setError]=useState("");
 const fiscal=useRemote<{content:{id:string;status:string;fullDocumentNumber:string}[]}>("sales/"+sale.id+"/fiscal-status");
 const existing=fiscal.data?.content.find(invoice=>!["REJECTED","VOIDED"].includes(invoice.status));
 const original=useRemote<RemoteCustomer>("customers/"+sale.customerId);
 const customer=chosenCustomer??(original.data&&!original.data.isGeneric?customerModel(original.data):undefined);
 const valid=!!customer&&customer.enabled!==false&&(type==="FACTURA"?customer.documentType==="RUC"&&/^\d{11}$/.test(customer.document)&&!!customer.address.trim():["DNI","RUC","CE"].includes(customer.documentType)&&!!customer.document);
 return <><Modal title="Convertir a factura o boleta" className="ms-fiscal-modal" onClose={()=>{if(!busy)onClose();}}><form className="ms-fiscal-form" onSubmit={async event=>{event.preventDefault();if(!onConvert||!valid||!customer||busy||existing||fiscal.loading)return;setBusy(true);setError("");try{await onConvert({saleId:sale.id,documentType:type,customerId:customer.id});onClose();}catch(failure){setError((failure as Error).message);}finally{setBusy(false);}}}>
 <h2>Convertir a factura o boleta</h2><p>Convierte la nota de venta en un comprobante electrónico.</p>
 <div className="ms-fiscal-summary"><div><small>NOTA DE VENTA</small><strong>{sale.documentNumber||orderLabel(sale)}</strong></div><div><small>TOTAL</small><strong>S/ {Number(sale.total).toFixed(2)}</strong></div><div><small>CLIENTE SELECCIONADO</small><strong>{customer?.name||sale.customerName}</strong><span>{customer?customer.documentType+" · "+customer.document:"Selecciona un cliente identificado"}</span></div></div>
 {existing&&<p className="ms-fiscal-pending" role="status">Esta venta ya tiene el comprobante {existing.fullDocumentNumber}. <Link href="/comprobantes">Consultar en Comprobantes</Link></p>}
 <label>Comprobante destino<Picker label="Comprobante destino" value={type} options={(["BOLETA","FACTURA"] as const).map(documentType=>{const configured=series.find(item=>item.documentType===documentType);return {id:documentType,label:documentType+(configured?" ("+configured.seriesCode+")":""),detail:configured?"Correlativo actual: "+configured.lastNumber:undefined};})} onChange={value=>{setType(value as "BOLETA"|"FACTURA");setError("");}}/></label>
 <label>Cliente para el comprobante<div className="ms-fiscal-customer"><BackendCustomerPicker value={customer?.id??""} selected={customer} onChange={setCustomer}/>{canEditCustomer&&<button type="button" disabled={!customer||busy} onClick={async()=>{if(!customer)return;setBusy(true);setError("");try{setEditing(await salesRequest<RemoteCustomer>("customers/"+customer.id));}catch(failure){setError((failure as Error).message);}finally{setBusy(false);}}}><Pencil size={15}/>Editar cliente</button>}</div></label>
 {customer&&!valid&&<p className="ms-fiscal-validation">{type==="FACTURA"?"Selecciona un cliente con RUC de 11 dígitos y dirección.":"Selecciona un cliente con DNI, RUC o carné de extranjería registrado."}</p>}
 {!onConvert&&<div className="ms-fiscal-pending" role="status"><Info size={16}/><span>La emisión se habilitará al conectar Facturación. Esta nota de venta se conserva.</span></div>}
 {(error||original.error)&&<p role="alert" className="ms-fiscal-validation">{error||original.error}</p>}
 <footer><button type="button" disabled={busy} onClick={onClose}>Cancelar</button><button type="submit" className="sh-primary" disabled={busy||!valid||!onConvert||!!existing||fiscal.loading} title={!onConvert?"Pendiente de conectar el servicio de Facturación":undefined}><ArrowRightLeft size={15}/>{busy?"Procesando...":"Convertir"}</button></footer>
 </form></Modal>{editing&&<CustomerForm initial={customerModel(editing)} quick={false} onClose={()=>setEditing(undefined)} onSave={async input=>{const saved=await saveCustomer(input,editing);setCustomer(customerModel(saved));setEditing(undefined);}}/>}</>;
}
