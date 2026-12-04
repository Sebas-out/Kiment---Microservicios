"use client";
import {useEffect,useState} from "react";
import {useBranchOptions} from "@/features/branches/use-branch-options";
import {Filters} from "@/features/dashboard/components/filters";
import {Panel,NoData} from "@/features/dashboard/components/panel";
import {presetRange,validRange,limaDate} from "@/features/dashboard/filters";
import type {DashboardFilters,DatePreset} from "@/features/dashboard/types";
import {useRemote,qs} from "@/features/ms03/api";
import {RankingChart,CancellationChart,UserEvolution,MetricTabs} from "./charts";
import type {UserReportData,UserMetric} from "./model";
import "@/features/dashboard/dashboard.css";
import "./users-report.css";
export function UsersReport({today:initialToday,admin}:{today:string;admin:boolean}){
 const [today,setToday]=useState(initialToday);
 const [filters,setFilters]=useState<DashboardFilters>({preset:"today",...presetRange("today",today),branchId:null});const [metric,setMetric]=useState<UserMetric>("amount");
 const branches=useBranchOptions(admin,false);const invalid=!validRange(filters.from,filters.to)||filters.to>today||(Date.parse(filters.to)-Date.parse(filters.from))/86400000>365;
 useEffect(()=>{function refreshDay(){const day=limaDate();setToday(day);setFilters(current=>{if(current.preset==="custom")return current;const range=presetRange(current.preset,day);return current.from===range.from&&current.to===range.to?current:{...current,...range};});}const timer=setInterval(refreshDay,60000);window.addEventListener("focus",refreshDay);return()=>{clearInterval(timer);window.removeEventListener("focus",refreshDay);};},[]);
 const result=useRemote<UserReportData>(invalid?null:"reports/sales/users?"+qs({from:filters.from,to:filters.to,branchId:filters.branchId}));
 function choose(preset:DatePreset){setFilters(current=>({...current,preset,...presetRange(preset==="custom"?"today":preset,today)}));}
 const users=invalid?[]:result.data?.users??[];
 return <div className="dashboard-4b ur-report"><Filters value={filters} today={today} admin={admin} branches={branches} onPreset={choose} onDate={(key,value)=>setFilters(current=>({...current,preset:"custom",[key]:value}))} onBranch={branchId=>setFilters(current=>({...current,branchId:branchId||null}))} onRefresh={result.reload} invalid={invalid} loading={result.loading}/>
 <p className="dash-availability" role="status">{result.loading?"Consultando rendimiento por usuario…":result.error||"Usuarios con ventas o anulaciones en el período · America/Lima."}</p>
 {result.error?<section className="admin-card"><NoData>{result.error}</NoData></section>:<>
 <Panel title="KPIs por usuario" description="Cambia la métrica para comparar el rendimiento. Se muestran hasta 10 usuarios con mayor valor."><MetricTabs value={metric} onChange={setMetric} options={[["amount","Monto"],["sales","Ventas"],["average","Ticket promedio"]]}/><RankingChart users={users} metric={metric}/></Panel>
 <div className="dash-secondary-grid"><Panel title="Ranking por monto" description="Ingreso confirmado generado por cada vendedor en el período."><RankingChart users={users} metric="amount"/></Panel><Panel title="Ranking por comprobantes" description="Cantidad de ventas confirmadas por usuario."><RankingChart users={users} metric="sales"/></Panel></div>
 <Panel title="Control de anulaciones" description="Cantidad e importe de ventas anuladas, atribuidas al vendedor que registró la venta."><CancellationChart users={users}/></Panel>
 <Panel title="Evolución diaria por usuario" description="Compara los cinco principales usuarios según la métrica elegida. Puedes ocultar líneas desde la leyenda.">{result.data&&!invalid?<UserEvolution data={result.data}/>:<NoData>{result.loading?"Preparando evolución diaria…":"Selecciona un período válido."}</NoData>}</Panel>
 <p className="ur-footnote">Montos y ticket promedio incluyen ventas confirmadas; borradores excluidos. Las anulaciones se muestran aparte y se agrupan por la fecha de registro de la venta, no por el administrador que realizó la anulación.</p>
 </>}
 </div>;
}
