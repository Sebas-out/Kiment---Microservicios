"use client";
/* eslint-disable @next/next/no-img-element -- Authenticated same-origin logo must retain session cookies. */
import {useState} from "react";
import {Factory} from "lucide-react";
import {Brand} from "@/components/brand";
import {useCompanyBranding} from "./branding-client";
function Logo({src}:{src?:string}){const [failed,setFailed]=useState(false);return <span className={"admin-brand-icon"+(src&&!failed?" admin-company-logo":"")} aria-hidden="true">{src&&!failed?<img src={src} alt="" onError={()=>setFailed(true)}/>:<Factory size={20} strokeWidth={1.3}/>}</span>;}
export function CompanySidebarBrand(){const branding=useCompanyBranding();return <><Logo key={branding.logoUrl??"default"} src={branding.logoUrl}/>{branding.data?<div className="brand admin-company-brand" aria-label={branding.data.name+", RUC "+branding.data.ruc}><span className="brand-name" title={branding.data.name}>{branding.data.name}</span><span className="brand-caption">RUC {branding.data.ruc}</span></div>:<Brand/>}</>;}
