"use client";
import {toast} from "sonner";
import {FileText,ArrowUpRight} from "lucide-react";
import {showSystemNotice} from "@/components/system-notice";
import {openBackendPdf} from "./api";
export function completedDocument({kind,id,number,total,format="A4",updated=false}:{kind:"sales"|"quotations";id:string;number:string;total:number;format?:string;updated?:boolean}){
 const path=kind+"/"+id+"/documents/pdf"+(kind==="sales"?"?format="+format:"");
 const detail=kind==="sales"?"/historial-ventas/"+id:"/historial-cotizaciones?detail="+encodeURIComponent(id);
 // One activity slot: rapid sales replace this acknowledgement instead of stacking.
 showSystemNotice({id:"commercial-activity",type:"success",title:kind==="sales"?"Venta registrada":updated?"Cotización actualizada":"Cotización registrada",duration:4000,description:<div className="system-notice-meta"><span>{number}</span><b>S/ {Number(total).toFixed(2)}</b></div>,actions:[{label:"Ver PDF",icon:<FileText size={14}/>,primary:true,onClick:()=>{void openBackendPdf(path).catch(e=>toast.error(e.message));}},{label:"Ver detalle",icon:<ArrowUpRight size={14}/>,href:detail}]});
}
