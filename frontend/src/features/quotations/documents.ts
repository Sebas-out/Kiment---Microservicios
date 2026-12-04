import {quoteSubtotal,quoteTotal,type Quotation} from "./store";
import {downloadBlob} from "@/features/sales-history/documents";
import {peruDate,peruTime} from "@/features/sales-history/store";
export async function quotationPdf(quote:Quotation,download=false){
 const popup=download?null:window.open("","_blank");if(!download&&!popup)throw Error("Permite las ventanas emergentes para abrir la cotización.");if(popup){popup.opener=null;popup.document.body.textContent="Preparando cotización…";}
 try{const {jsPDF}=await import("jspdf");const pdf=new jsPDF();const text=(v:string,x:number,y:number,size=9,bold=false)=>{pdf.setFont("helvetica",bold?"bold":"normal");pdf.setFontSize(size);pdf.text(v,x,y);};let y=20;
 text("KIMENTS",14,y,22,true);text("COTIZACIÓN",143,y,16,true);y+=9;text("TIENDA DE ROPA",14,y,8);text(quote.number,143,y,9);y+=9;text("SIMULACIÓN LOCAL · NO ES UN COMPROBANTE DE PAGO",14,y,8,true);y+=12;
 for(const line of ["Cliente: "+quote.customer.name,"Documento: "+(quote.customer.document||"Sin documento"),"Contacto: "+(quote.customer.phone||quote.customer.email),"Sucursal: "+quote.branch,"Fecha: "+peruDate(quote.createdAt)+" "+peruTime(quote.createdAt),"Estado: "+quote.status]){const lines=pdf.splitTextToSize(line,180);pdf.setFontSize(9);pdf.text(lines,14,y);y+=lines.length*5+2;}
 function header(){pdf.setFillColor(30,41,59);pdf.rect(14,y,182,8,"F");pdf.setTextColor(255,255,255);text("PRODUCTO / VARIANTE",17,y+5,9,true);text("CANT.",125,y+5,9,true);text("P. UNIT",146,y+5,9,true);text("IMPORTE",173,y+5,9,true);pdf.setTextColor(20,30,45);y+=13;}header();
 for(const item of quote.items){if(y>255){pdf.addPage();y=18;header();}const lines=pdf.splitTextToSize(item.name+" · "+item.color+" / "+item.size,100);pdf.setFontSize(9);pdf.text(lines,17,y);text(String(item.quantity),127,y);text((item.unitPrice/100).toFixed(2),148,y);text((item.unitPrice*item.quantity/100).toFixed(2),175,y);y+=lines.length*5;text(item.sku,17,y,7);y+=8;pdf.setDrawColor(225,230,238);pdf.line(14,y-3,196,y-3);}
 if(y+48>274){pdf.addPage();y=20;}y+=6;text("Subtotal: S/ "+(quoteSubtotal(quote)/100).toFixed(2),140,y);y+=7;text("Descuento: S/ "+(quote.discount/100).toFixed(2),140,y);y+=8;text("TOTAL: S/ "+(quoteTotal(quote)/100).toFixed(2),140,y,11,true);y+=12;
 const obs=pdf.splitTextToSize("Observaciones: "+(quote.observations||"Sin observaciones registradas"),180);for(const line of obs){if(y>275){pdf.addPage();y=20;}text(line,14,y,9);y+=5;}text("Cotizar no reserva stock ni registra pagos. Disponibilidad sujeta a confirmación.",14,287,7);
 const blob=pdf.output("blob");if(download)downloadBlob(blob,quote.number+".pdf");else if(popup){const url=URL.createObjectURL(blob);popup.location.href=url;setTimeout(()=>URL.revokeObjectURL(url),120000);}
 }catch(error){popup?.close();throw error;}
}
