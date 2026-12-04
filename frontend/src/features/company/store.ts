"use client";
import {useCallback,useSyncExternalStore,useEffect,useState,useRef} from "react";
import {brandingChanged} from "./branding-events";
import {formValues} from "./form-values";
import {z} from "zod";
const companySchema=z.object({legalName:z.string().trim().min(1).max(180),tradeName:z.string().trim().min(1).max(120),businessName:z.string().trim().min(1).max(200),ruc:z.string().regex(/^\d{11}$/),email:z.string().email().max(254),phone:z.string().regex(/^[+\d ()-]{7,20}$/),address:z.string().trim().min(1).max(350),department:z.string(),province:z.string(),district:z.string(),ubigeo:z.string().regex(/^\d{6}$/),establishment:z.string().regex(/^\d{4}$/),electronicEnabled:z.boolean(),logo:z.string().max(2200000).refine(v=>!v||/^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/.test(v)),createdAt:z.string(),updatedAt:z.string()});
const sunatSchema=z.object({environment:z.enum(["BETA","PRODUCCION"]),enabled:z.boolean(),solUser:z.string().trim().max(60),billUrl:z.string().max(500),ticketUrl:z.string().max(500),tokenUrl:z.string().max(500),cpeUrl:z.string().max(500),igv:z.number().min(0).max(100),clientId:z.string().trim().max(180),mode:z.enum(["SIMULADO","REAL"]),createdAt:z.string(),updatedAt:z.string()});
const schema=z.object({company:companySchema.nullable(),sunat:sunatSchema.nullable()});
export type Company=z.infer<typeof companySchema>;export type SunatConfig=z.infer<typeof sunatSchema>;
export type CompanyState=z.infer<typeof schema>;
export const emptyCompany:Company={legalName:"",tradeName:"",businessName:"",ruc:"",email:"",phone:"",address:"",department:"",province:"",district:"",ubigeo:"",establishment:"0000",electronicEnabled:false,logo:"",createdAt:"",updatedAt:""};
export const emptySunat:SunatConfig={environment:"BETA",enabled:false,solUser:"",billUrl:"",ticketUrl:"",tokenUrl:"",cpeUrl:"",igv:18,clientId:"",mode:"SIMULADO",createdAt:"",updatedAt:""};
const empty:CompanyState={company:null,sunat:null};const cache=new Map<string,CompanyState>();const errors=new Map<string,string>();const eventName="kiments:company-settings";
function seed():CompanyState{const now=new Date().toISOString();return {company:{...emptyCompany,legalName:"KIMENTS DEMO",tradeName:"KIMENTS.PE",businessName:"EMPRESA DE DEMOSTRACIÓN",ruc:"20000000001",email:"empresa@example.invalid",phone:"900000001",address:"Dirección ficticia para demostración",department:"15",province:"1501",district:"150115",ubigeo:"150115",createdAt:now,updatedAt:now},sunat:null};}
function read(key:string,demo:boolean){if(typeof window==="undefined")return empty;if(cache.has(key))return cache.get(key)!;try{const raw=sessionStorage.getItem(key);if(raw){const parsed=schema.safeParse(JSON.parse(raw));if(!parsed.success)throw Error();cache.set(key,parsed.data);}else cache.set(key,demo?seed():empty);}catch{cache.set(key,empty);errors.set(key,"No se pudo leer la configuración local. No se sobrescribirá automáticamente.");}return cache.get(key)!;}
function subscribe(callback:()=>void){window.addEventListener(eventName,callback);return()=>window.removeEventListener(eventName,callback);}
function useLocalCompanySettings(accountId:string,demo:boolean){const key="kiments:company-settings:v1:"+accountId;const snapshot=useCallback(()=>read(key,demo),[key,demo]);const state=useSyncExternalStore(subscribe,snapshot,()=>empty);
 function write(next:CompanyState){if(errors.has(key))return errors.get(key);const parsed=schema.safeParse(next);if(!parsed.success)return "Revisa los campos obligatorios y el formato de los datos.";try{sessionStorage.setItem(key,JSON.stringify(parsed.data));}catch{return "No se pudo guardar la configuración local. El logo puede superar el espacio disponible.";}cache.set(key,parsed.data);window.dispatchEvent(new Event(eventName));}
 function saveCompany(input:Company){const current=read(key,demo);const now=new Date().toISOString();return write({...current,company:{...input,createdAt:current.company?.createdAt||now,updatedAt:now}});}
 // Explicitly project public metadata: credentials and certificate bytes are never serialized.
 function saveSunat(input:SunatConfig){const current=read(key,demo);if(!current.company)return "Guarda primero la información de Empresa.";const now=new Date().toISOString();const result=sunatSchema.safeParse(input);if(!result.success)return "Revisa la configuración SUNAT.";return write({...current,sunat:{...result.data,createdAt:current.sunat?.createdAt||now,updatedAt:now}});}
 function refresh(){cache.delete(key);errors.delete(key);read(key,demo);window.dispatchEvent(new Event(eventName));}
 return {state,saveCompany,saveSunat,refresh,error:errors.get(key)};
}

export type SunatSecrets={solPassword?:string;clientSecret?:string;certificate?:File;certificatePassword?:string};
export async function billingRequest<T>(path:string,method="GET",body?:unknown):Promise<T>{
 const multipart=body instanceof FormData;
 const response=await fetch("/api/billing/"+path,{method,credentials:"same-origin",cache:"no-store",headers:multipart?{}:{"Content-Type":"application/json"},body:body===undefined?undefined:multipart?body:JSON.stringify(body),signal:AbortSignal.timeout(40000)});
 if(!response.ok){const problem=await response.json().catch(()=>({}));throw Object.assign(Error(problem.detail??problem.error??"No se pudo conectar con Facturación"),{status:response.status,code:problem.code});}
 return response.status===204?undefined as T:await response.json() as T;
}
export function useCompanySettings(accountId:string,demo:boolean){
 const local=useLocalCompanySettings(accountId,demo);
 const [state,setState]=useState<CompanyState>(empty);const [error,setError]=useState<string>();
 const companyVersion=useRef<number>(undefined);const sunatVersion=useRef<number>(undefined);const refreshId=useRef(0);
 const [sunatStatus,setSunatStatus]=useState({hasSolPassword:false,hasCertificate:false,certificateName:""});
 const refreshRemote=useCallback(async()=>{
  const requestId=++refreshId.current;
  try{
   const c=await billingRequest<Company & {version:number;hasLogo:boolean}>("company");
   const config=await billingRequest<SunatConfig & {version:number;integrationMode:SunatConfig["mode"];igvRate:number;consultUrl:string;effectiveBillUrl:string;hasSolPassword:boolean;hasActiveCertificate:boolean;activeCertificate?:{originalFileName?:string;fileName?:string}}>("sunat/config");
   if(requestId!==refreshId.current)return;
   companyVersion.current=c.version;sunatVersion.current=config.version;
   setState({company:{...formValues(emptyCompany,c),logo:c.hasLogo?"/api/billing/company/logo?v="+c.version:""},sunat:formValues(emptySunat,{...config,igv:config.igvRate==null?18:Number(config.igvRate),mode:config.integrationMode??"SIMULADO",ticketUrl:config.consultUrl??""})});
   setSunatStatus({hasSolPassword:!!config.hasSolPassword,hasCertificate:!!config.hasActiveCertificate,certificateName:config.activeCertificate?.originalFileName??config.activeCertificate?.fileName??(config.hasActiveCertificate?"Certificado guardado":"")});setError(undefined);
  }catch(e){if(requestId!==refreshId.current)return;if((e as {code?:string}).code==="COMPANY_NOT_CONFIGURED"){setState(empty);setError(undefined);}else setError((e as Error).message);}

 },[]);
 async function refresh(){if(demo){local.refresh();return;}return refreshRemote();}
 useEffect(()=>{if(demo)return;const timer=setTimeout(()=>{setState(empty);void refreshRemote();},0);return()=>{clearTimeout(timer);refreshId.current++;};},[accountId,demo,refreshRemote]);
 async function saveCompany(input:Company){
  if(demo)return local.saveCompany(input);
  try{
   const {logo,createdAt,updatedAt,...fields}=input;
   void createdAt;void updatedAt;
   const saved=await billingRequest<Company & {version:number}>("company",state.company?"PATCH":"POST",{...fields,...(state.company?{expectedVersion:companyVersion.current}:{})});
   companyVersion.current=saved.version;let result=saved;
   if(logo.startsWith("data:")){const blob=await (await fetch(logo)).blob();const form=new FormData();form.append("file",blob,"logo."+(blob.type==="image/jpeg"?"jpg":blob.type.split("/")[1]));result=await billingRequest<Company & {version:number;hasLogo:boolean}>("company/logo","POST",form);}
   else if(!logo&&state.company?.logo)result=await billingRequest<Company & {version:number;hasLogo:boolean}>("company/logo","DELETE");
   companyVersion.current=result.version;setState(previous=>({...previous,company:{...formValues(emptyCompany,{...input,...result}),logo:logo?"/api/billing/company/logo?v="+result.version:""}}));
   setError(undefined);return undefined;
  }catch(e){return (e as Error).message;}finally{brandingChanged();}
 }
 async function saveSunat(input:SunatConfig,secrets:SunatSecrets={}){
  if(demo)return local.saveSunat(input);
  try{
   const saved=await billingRequest<{version:number}>("sunat/config","PUT",{environment:input.environment,integrationMode:input.mode,enabled:input.enabled,solUser:input.solUser,igvRate:input.igv,boletaDispatchMode:"INDIVIDUAL",expectedVersion:sunatVersion.current,...(secrets.solPassword?{solPassword:secrets.solPassword}:{}),...(secrets.clientSecret?{clientSecret:secrets.clientSecret}:{})});
   sunatVersion.current=saved.version;
   if(secrets.certificate){const form=new FormData();form.append("file",secrets.certificate);form.append("password",secrets.certificatePassword??"");await billingRequest("sunat/certificate","POST",form);}
   await refresh();return undefined;
  }catch(e){await refresh();return (e as Error).message;}
 }
 return {state:demo?local.state:state,error:demo?local.error:error,saveCompany,saveSunat,refresh,sunatStatus};
}
