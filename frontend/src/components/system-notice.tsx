"use client";
import Link from "next/link";
import type {ReactNode} from "react";
import {CircleCheck,TriangleAlert,Info,CircleAlert,X} from "lucide-react";
import {toast} from "sonner";
import "./system-notice.css";
type NoticeAction={label:string;icon?:ReactNode;href?:string;onClick?:()=>void;primary?:boolean};
type NoticeOptions={id:string;title:string;description?:ReactNode;type?:"success"|"info"|"warning"|"error";actions?:NoticeAction[];duration?:number};
/** Reusable visual shell. Delivery of administrative announcements is separate. */
export function showSystemNotice({id,title,description,type="info",actions=[],duration}:NoticeOptions){
 const milliseconds=duration??(type==="success"?4000:type==="info"?6000:9000);
 const Icon=type==="success"?CircleCheck:type==="warning"?TriangleAlert:type==="error"?CircleAlert:Info;
 return toast.custom(notificationId=><section className="system-notice" data-kind={type} aria-label={title}><span className="system-notice-icon"><Icon size={21} strokeWidth={1.8}/></span><div className="system-notice-content"><strong>{title}</strong>{description&&<div className="system-notice-description">{description}</div>}{actions.length>0&&<div className="system-notice-actions">{actions.map(action=>action.href?<Link key={action.label} className={action.primary?"is-primary":""} href={action.href} onClick={()=>toast.dismiss(notificationId)}>{action.icon}{action.label}</Link>:<button type="button" key={action.label} className={action.primary?"is-primary":""} onClick={()=>{action.onClick?.();toast.dismiss(notificationId);}}>{action.icon}{action.label}</button>)}</div>}</div><button type="button" className="system-notice-close" aria-label="Cerrar notificación" onClick={()=>toast.dismiss(notificationId)}><X size={15}/></button></section>,{id,duration:milliseconds,position:"top-right",unstyled:true,className:"kiments-system-toast",closeButton:false});
}
