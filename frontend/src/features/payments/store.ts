"use client";
import {useCallback,useSyncExternalStore} from "react";
import {z} from "zod";
const methodSchema=z.object({id:z.string(),name:z.string().trim().min(1).max(60),description:z.string().max(250),accounts:z.array(z.string().trim().min(1).max(150)).max(10),enabled:z.boolean(),kind:z.enum(["EFECTIVO","PLIN","YAPE","TRANSFERENCIA","TARJETA","CUSTOM"])});
const ruleSchema=z.object({enabled:z.boolean(),reference:z.boolean(),date:z.boolean(),time:z.boolean()});
const schema=z.object({methods:z.array(methodSchema),branches:z.record(z.string(),z.record(z.string(),ruleSchema))});
export type PaymentMethod=z.infer<typeof methodSchema>;
export type PaymentRule=z.infer<typeof ruleSchema>;
export type PaymentState=z.infer<typeof schema>;
const defaults:PaymentState={methods:[
 {id:"EFECTIVO",name:"EFECTIVO",description:"Pago en caja",accounts:[],enabled:true,kind:"EFECTIVO"},
 {id:"PLIN",name:"PLIN",description:"Transferencia rápida",accounts:[],enabled:true,kind:"PLIN"},
 {id:"TARJETA",name:"TARJETA",description:"Crédito o débito",accounts:[],enabled:false,kind:"TARJETA"},
 {id:"TRANSFERENCIA",name:"TRANSFERENCIA",description:"Bancos nacionales",accounts:[],enabled:true,kind:"TRANSFERENCIA"},
 {id:"YAPE",name:"YAPE",description:"Pago con QR o número",accounts:[],enabled:true,kind:"YAPE"}],branches:{}};
const cache=new Map<string,PaymentState>();const errors=new Map<string,string>();const eventName="kiments:payments-changed";
const normalize=(s:string)=>s.normalize("NFD").replace(/[\u0300-\u036f]/g,"").trim().toLowerCase();
export function paymentRule(state:PaymentState,branch:string,id:string):PaymentRule{return state.branches[branch]?.[id]??{enabled:true,reference:false,date:false,time:false};}
function read(key:string):PaymentState{if(typeof window==="undefined")return defaults;if(cache.has(key))return cache.get(key)!;try{const raw=sessionStorage.getItem(key);if(raw){const result=schema.safeParse(JSON.parse(raw));if(!result.success)throw Error();cache.set(key,result.data);}else cache.set(key,defaults);}catch{errors.set(key,"No se pudo leer la configuración local. No se sobrescribirán estos datos.");cache.set(key,defaults);}return cache.get(key)!;}
function subscribe(callback:()=>void){window.addEventListener(eventName,callback);return()=>window.removeEventListener(eventName,callback);}
export function usePayments(accountId:string){
 const key="kiments:payment-drafts:v1:"+accountId;
 const snapshot=useCallback(()=>read(key),[key]);const state=useSyncExternalStore(subscribe,snapshot,()=>defaults);
 function write(next:PaymentState):string|undefined{if(errors.has(key))return errors.get(key);const parsed=schema.safeParse(next);if(!parsed.success)return "Revisa los datos del método de pago.";try{sessionStorage.setItem(key,JSON.stringify(parsed.data));}catch{return "El navegador no pudo guardar los cambios locales.";}cache.set(key,parsed.data);window.dispatchEvent(new Event(eventName));}
 function save(method:PaymentMethod){const current=read(key);if(current.methods.some(item=>item.id!==method.id&&normalize(item.name)===normalize(method.name)))return "Ya existe un método con ese nombre.";return write({...current,methods:current.methods.some(item=>item.id===method.id)?current.methods.map(item=>item.id===method.id?method:item):[...current.methods,method]});}
 function remove(id:string){const current=read(key);return write({...current,methods:current.methods.filter(item=>item.id!==id)});}
 function saveRules(branch:string,rules:Record<string,PaymentRule>){if(!branch)return "Selecciona una sucursal.";const current=read(key);return write({...current,branches:{...current.branches,[branch]:rules}});}
 return {state,save,remove,saveRules,error:errors.get(key)};
}
