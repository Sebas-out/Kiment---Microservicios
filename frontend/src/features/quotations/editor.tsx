"use client";
import Link from "next/link";
import {Pos} from "@/features/sales/pos";
import {useQuotations} from "./store";
import type {CustomerRecord} from "@/features/customers/store";
export function QuotationEditor(props:{accountId:string;seller:string;canReadBranches:boolean;assignedBranchId:string|null;demoCustomers?:CustomerRecord[];quotationId?:string}){const store=useQuotations(props.accountId,!!props.demoCustomers?.length);const record=store.records.find(q=>q.id===props.quotationId);if(props.quotationId&&!store.ready)return <p>Cargando cotización...</p>;if(props.quotationId&&(!record||record.status!=="ACTIVA"))return <div className="sh-empty"><h2>{record?"Esta cotización ya fue convertida":"Cotización no disponible"}</h2><p>Las cotizaciones convertidas conservan su información y no se editan.</p><Link href="/historial-cotizaciones">Volver al historial</Link></div>;return <Pos key={props.quotationId??"new-quotation"} {...props} quotationMode/>;}
