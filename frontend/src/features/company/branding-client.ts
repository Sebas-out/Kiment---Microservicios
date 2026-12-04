"use client";
import {useEffect,useState} from "react";
import {billingRequest} from "./store";
import {brandingEvent} from "./branding-events";
import {restoreSession,sessionGeneration} from "@/features/auth/session-client";
export type CompanyBranding={name:string;businessName:string;ruc:string;hasLogo:boolean;logoVersion:string};
export function useCompanyBranding(){
 const [data,setData]=useState<CompanyBranding>();const [error,setError]=useState("");const [loading,setLoading]=useState(true);
 useEffect(()=>{let active=true;let sequence=0;
  async function load(){const request=++sequence;try{const generation=sessionGeneration();let result:CompanyBranding;try{result=await billingRequest<CompanyBranding>("branding");}catch(e){if((e as {status?:number}).status!==401)throw e;await restoreSession(generation);result=await billingRequest<CompanyBranding>("branding");}if(active&&request===sequence){setData(result);setError("");}}catch(e){if(active&&request===sequence){setData(undefined);setError((e as Error).message);}}finally{if(active&&request===sequence)setLoading(false);}}
  const refresh=()=>void load();const timer=setTimeout(refresh,0);window.addEventListener(brandingEvent,refresh);window.addEventListener("focus",refresh);
  return()=>{active=false;clearTimeout(timer);window.removeEventListener(brandingEvent,refresh);window.removeEventListener("focus",refresh);};
 },[]);
 return {data,error,loading,logoUrl:data?.hasLogo?"/api/billing/branding/logo?v="+encodeURIComponent(data.logoVersion):undefined};
}
