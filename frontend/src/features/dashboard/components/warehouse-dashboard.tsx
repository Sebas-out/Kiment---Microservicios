"use client";
import {useEffect,useState} from "react";
import Link from "next/link";
import {Warehouse,Package,Boxes,TriangleAlert,Image,Layers3,RefreshCw,Plus,ArrowUpRight,Sparkles} from "lucide-react";
import {catalogRequest} from "@/features/products/catalog-api";
import {Panel,NoData} from "./panel";
import {DonutChart,BreakdownChart} from "./charts";
import {StockList} from "./lists";
import {formatCount} from "../filters";
import type {CriticalStock} from "../types";
import "../dashboard.css";
import "../warehouse.css";
type Metrics={products:number;variants:number;units:number;outOfStock:number;lowStock:number;withPhotos:number;newProducts:number;categories:number};
type Result={metrics:Metrics;categories:{label:string;value:number}[];recent:{id:string;name:string;category:string;createdAt:string}[];alerts:CriticalStock[]};
export function WarehouseDashboard({branchName,canAdjust,canReadMovements}:{branchName:string;canAdjust:boolean;canReadMovements:boolean}){
 const [revision,setRevision]=useState(0);const [result,setResult]=useState<{revision:number;data?:Result;error?:string}>();
 useEffect(()=>{let active=true;catalogRequest<Result>("stock/dashboard").then(data=>{if(active)setResult({revision,data});}).catch(error=>{if(active)setResult({revision,error:error.message});});return()=>{active=false;};},[revision]);
 const current=result?.revision===revision?result:undefined;const data=current?.data;const loading=!current;const metrics=data?.metrics;
 const cards=[['Productos registrados','products',Package],['Variantes activas','variants',Boxes],['Unidades en sucursal','units',Warehouse],['Sin stock','outOfStock',TriangleAlert],['Stock bajo · 1 a 3','lowStock',TriangleAlert],['Productos con foto','withPhotos',Image],['Nuevos · últimos 7 días','newProducts',Sparkles],['Categorías en uso','categories',Layers3]] as const;
 const healthy=metrics?Math.max(0,metrics.variants-metrics.outOfStock-metrics.lowStock):0;
 return <div className="dashboard-4b warehouse-dashboard"><section className="wh-hero"><div className="wh-hero-icon"><Warehouse size={28}/></div><div><span className="wh-eyebrow">PANEL DE ALMACÉN</span><h2>Tu inventario, bajo control</h2><p>{branchName} · Existencias actuales y novedades del catálogo.</p></div><button className="dash-refresh" disabled={loading} onClick={()=>setRevision(n=>n+1)}><RefreshCw size={15} className={loading?"dash-spinning":""}/>Actualizar</button></section>
 <div className="wh-actions"><Link href="/productos"><Package size={16}/>Gestionar productos<ArrowUpRight size={14}/></Link>{canReadMovements&&<Link href="/movimientos"><Plus size={16}/>{canAdjust?"Registrar movimiento":"Ver movimientos"}<ArrowUpRight size={14}/></Link>}<small>Catálogo compartido · Stock limitado a tu sucursal.</small></div>
 {current?.error?<section className="admin-card" role="alert"><NoData>{current.error}</NoData></section>:<><div className="dash-metrics">{cards.map(([label,key,Icon])=><section className="admin-card dash-metric" key={key} data-alert={key==="outOfStock"||key==="lowStock"}><div><h3>{label}</h3><span className="dash-metric-icon"><Icon size={18}/></span></div><p>{loading?<span className="dash-skeleton" aria-label="Cargando"/>:formatCount(metrics?.[key]??0)}</p></section>)}</div>
 <div className="dash-secondary-grid"><Panel title="Salud del inventario" description="Variantes activas según sus existencias en esta sucursal."><DonutChart data={metrics?[{label:"Stock suficiente",value:healthy},{label:"Stock bajo",value:metrics.lowStock},{label:"Sin stock",value:metrics.outOfStock}]:[]} empty={loading?"Cargando inventario…":"Todavía no hay variantes registradas."}/></Panel><Panel title="Productos por categoría" description="Distribución de los productos activos del catálogo compartido."><BreakdownChart data={data?.categories??[]} empty={loading?"Cargando categorías…":"Todavía no hay productos registrados."}/></Panel></div>
 <Panel title="Prioridad de reposición" description="Hasta 10 variantes sin stock y 10 con 1 a 3 unidades. Las variantes sin existencias registradas cuentan como agotadas.">{loading?<NoData>Cargando existencias…</NoData>:<StockList data={data?.alerts??[]}/>}</Panel>
 <Panel title="Últimos productos registrados" description="Novedades del catálogo compartido; solo productos activos.">{loading?<NoData>Cargando productos…</NoData>:!data?.recent.length?<NoData>Los productos que registres aparecerán aquí.</NoData>:<div className="wh-recent">{data.recent.map(product=><Link href="/productos" key={product.id}><span className="wh-product-icon"><Package size={19}/></span><div><strong>{product.name}</strong><small>{product.category??"Sin categoría"}</small></div><time dateTime={product.createdAt}>{new Date(product.createdAt).toLocaleDateString("es-PE",{timeZone:"America/Lima",day:"2-digit",month:"short"})}</time><ArrowUpRight size={15}/></Link>)}</div>}</Panel></>}
 </div>;
}
