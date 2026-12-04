"use client";
import {useEffect,useState} from "react";
import type {DashboardFilters,DashboardResult,DatePreset} from "../types";
import {presetRange,validRange,limaDate} from "../filters";
import {loadDashboard} from "../adapter";
import {useBranchOptions} from "@/features/branches/use-branch-options";
import {Filters} from "./filters";import {Metrics} from "./metrics";import {Panel,NoData} from "./panel";
import {SalesChart,BreakdownChart,DonutChart} from "./charts";import {StockList} from "./lists";
import "../dashboard.css";
export function Dashboard({today:initialToday,admin,inventory=true,assignedBranchName}:{today:string;admin:boolean;inventory?:boolean;assignedBranchName?:string}){
 const branches=useBranchOptions(admin,false);
 const [today,setToday]=useState(initialToday);
 const [filters,setFilters]=useState<DashboardFilters>({preset:"today",...presetRange("today",initialToday),branchId:null});
 const [result,setResult]=useState<{key:string;value?:DashboardResult;error?:string}>();const [revision,setRevision]=useState(0);
 const key=JSON.stringify(filters)+revision;
 const invalid=!validRange(filters.from,filters.to)||filters.to>today||(Date.parse(filters.to)-Date.parse(filters.from))/86400000>365;
 const current=result?.key===key?result:undefined;const loading=!invalid&&!current;
 useEffect(()=>{if(invalid)return;const controller=new AbortController();loadDashboard(filters,controller.signal,inventory).then(value=>{if(!controller.signal.aborted)setResult({key,value});}).catch(error=>{if(!controller.signal.aborted)setResult({key,error:error.message});});return()=>controller.abort();},[filters,invalid,key,inventory]);
 useEffect(()=>{function refreshDay(){const day=limaDate();setToday(day);setFilters(current=>current.preset==="custom"?current:{...current,...presetRange(current.preset,day)});}const timer=setInterval(refreshDay,60000);window.addEventListener("focus",refreshDay);return()=>{clearInterval(timer);window.removeEventListener("focus",refreshDay);};},[]);
 function choose(preset:DatePreset){const day=limaDate();setToday(day);setFilters(current=>({...current,preset,...presetRange(preset==="custom"?"today":preset,day)}));}
 const data=!invalid?current?.value?.data:undefined;
 return <div className="dashboard-4b">
 <Filters assignedBranchName={assignedBranchName} branches={branches} value={filters} today={today} admin={admin} onPreset={choose} onDate={(key,value)=>setFilters(current=>({...current,preset:"custom",[key]:value}))} onBranch={id=>setFilters(current=>({...current,branchId:id||null}))} onRefresh={()=>setRevision(v=>v+1)} invalid={invalid} loading={loading}/>
 <p className="dash-availability" role="status">{invalid?"Revisa las fechas seleccionadas.":current?.error??(loading?"Consultando ventas e inventario…":"Datos reales · America/Lima · Ventas confirmadas y anuladas; se excluyen borradores.")}</p>
 <Metrics totals={data?.totals} loading={loading}/>
 {current?.error?<section className="admin-card"><NoData>{current.error}</NoData></section>:<>
 <div className="dash-primary-grid"><Panel title="Tendencia de ventas" description={filters.from===filters.to?"Importe confirmado por hora del día seleccionado.":"Importe confirmado por día del período seleccionado."}><SalesChart data={data?.sales??[]}/></Panel><Panel title="Ingresos por método de pago" description="Importes aplicados según la fecha de operación; sin incluir vuelto."><DonutChart data={data?.payments??[]} money empty="Sin pagos en el período seleccionado."/></Panel></div>
 <div className="dash-secondary-grid"><Panel title="Top variantes más vendidas" description="Las cinco variantes con mayor salida en el período."><BreakdownChart data={data?.products.map(p=>({label:p.name+" · "+p.variant,value:p.quantity}))??[]} empty="Sin ventas en el período seleccionado."/></Panel><Panel title="Comprobantes por tipo" description="Notas de venta, boletas y facturas de ventas confirmadas."><BreakdownChart data={data?.documents??[]} empty="Sin comprobantes en el período seleccionado."/></Panel></div>
 <Panel title="Distribución por estado" description="Estado comercial de las ventas del período; la respuesta fiscal se consulta en Comprobantes."><DonutChart data={data?.statuses??[]} empty="Sin ventas en el período seleccionado."/></Panel>
 {inventory&&<Panel title="Stock crítico" description="Existencias actuales de la sucursal seleccionada. Hasta 10 agotados y 10 con stock de 1 a 3; no depende del período.">{current?.value?.stockError?<NoData>{current.value.stockError}</NoData>:<StockList data={data?.stock??[]} branchNames={Object.fromEntries((branches.items??[]).map(branch=>[branch.id,branch.name]))} allBranches={admin&&!filters.branchId}/>}</Panel>}
 </>}
 </div>;
}
