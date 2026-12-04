"use client";
import { useCallback, useSyncExternalStore } from "react";
import { z } from "zod";
import type { Customer } from "@/features/sales/model";
const schema = z.object({ id:z.string().min(1), name:z.string().min(1), documentType:z.enum(["DNI","RUC","CE","PASAPORTE","SIN_DOCUMENTO"]), document:z.string(), phone:z.string(), email:z.string(), address:z.string(), enabled:z.boolean(), createdAt:z.string(), updatedAt:z.string(), createdBy:z.string() });
export type CustomerRecord = z.infer<typeof schema>;
const empty:CustomerRecord[]=[];
const snapshots=new Map<string,CustomerRecord[]>();
const notices=new Map<string,string>();
const eventName="kiments:customer-drafts";
export const documentLabels:Record<Customer["documentType"],string>={SIN_DOCUMENTO:"Sin doc.",DNI:"DNI",RUC:"RUC",CE:"Carné de Extranjería",PASAPORTE:"Pasaporte"};
function read(key:string,seed:CustomerRecord[]=empty):CustomerRecord[]{
 if(typeof window==="undefined")return empty;
 if(snapshots.has(key))return snapshots.get(key)!;
 try{const raw=sessionStorage.getItem(key);const parsed=raw?z.array(schema).safeParse(JSON.parse(raw)):undefined;
  if(parsed&&!parsed.success)notices.set(key,"Los datos locales de clientes no tienen un formato válido. No se sobrescribirán automáticamente.");
  snapshots.set(key,parsed?.success?parsed.data:raw?[]:seed);
 }catch{snapshots.set(key,[]);notices.set(key,"No se pudieron leer los clientes guardados en esta pestaña.");}
 return snapshots.get(key)!;
}
function write(key:string,records:CustomerRecord[]):string|undefined{
 try{sessionStorage.setItem(key,JSON.stringify(records));}catch{return "El navegador no pudo guardar los clientes locales. Revisa el almacenamiento disponible.";}
 snapshots.set(key,records);notices.delete(key);window.dispatchEvent(new Event(eventName));
}
function subscribe(callback:()=>void){window.addEventListener(eventName,callback);return()=>window.removeEventListener(eventName,callback);}
export function useCustomers(accountId:string,actor:string,seed:CustomerRecord[]=empty){
 const key="kiments:customer-drafts:v1:"+accountId;
 const getSnapshot=useCallback(()=>read(key,seed),[key,seed]);
 const records=useSyncExternalStore(subscribe,getSnapshot,()=>empty);
 const save=(input:Customer & {enabled?:boolean}):string|undefined=>{
  if(notices.has(key))return notices.get(key);
  const current=read(key);const existing=current.find(item=>item.id===input.id);
  if(input.id==="generic")return "El cliente genérico no se modifica desde este módulo.";
  if(input.document&&current.some(item=>item.id!==input.id&&item.documentType===input.documentType&&item.document===input.document))return "Ya existe un cliente con ese tipo y número de documento.";
  const now=new Date().toISOString();const next:CustomerRecord={...input,name:input.name.trim(),document:input.document.trim(),email:input.email.trim(),address:input.address.trim(),enabled:input.enabled??existing?.enabled??true,createdAt:existing?.createdAt??now,updatedAt:now,createdBy:existing?.createdBy??actor};
  const parsed=schema.safeParse(next);if(!parsed.success)return "Revisa los datos del cliente.";
  return write(key,existing?current.map(item=>item.id===input.id?next:item):[next,...current]);
 };
 const remove=(id:string):string|undefined=>notices.get(key)??write(key,read(key).filter(item=>item.id!==id));
 const restore=(record:CustomerRecord):string|undefined=>{
  const current=read(key);if(current.some(item=>item.id===record.id||record.document&&item.documentType===record.documentType&&item.document===record.document))return "Ya existe un cliente con esos datos.";
  return write(key,[record,...current]);
 };
 return {records,save,remove,restore,error:notices.get(key)};
}
