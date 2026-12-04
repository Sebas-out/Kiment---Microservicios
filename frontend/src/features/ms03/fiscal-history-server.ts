import "server-only";
import {attachFiscalReference} from "./fiscal-history";
export async function enrichFiscalHistory(payload:unknown,token:string){
 async function row(value:unknown):Promise<unknown>{
  if(!value||typeof value!=="object")return value;
  const sale=value as {id:string;documentType:string};if(sale.documentType!=="NOTA_DE_VENTA"||!sale.id)return value;
  try{const base=process.env.BILLING_API_URL??"http://localhost:8084";
   const response=await fetch(new URL("/api/v1/invoices?saleId="+encodeURIComponent(sale.id)+"&size=100",base),{headers:{Authorization:"Bearer "+token},cache:"no-store",signal:AbortSignal.timeout(8000)});
   if(!response.ok)return value;const data=await response.json();return attachFiscalReference(sale,data.content??[]);
  }catch{return value;}
 }
 if(!payload||typeof payload!=="object")return payload;
 if("content" in payload&&Array.isArray(payload.content)){
  const content=[];for(let n=0;n<payload.content.length;n+=5)content.push(...await Promise.all(payload.content.slice(n,n+5).map(row)));
  return {...payload,content};
 }
 return row(payload);
}
