import {RefreshCw} from "lucide-react";
import type {Branch} from "@/features/branches/contracts";
import type {DashboardFilters,DatePreset} from "../types";
export function Filters({value,today,admin,assignedBranchName,onPreset,onDate,onBranch,onRefresh,invalid,loading,branches}:{
 value:DashboardFilters;today:string;admin:boolean;assignedBranchName?:string;onPreset:(p:DatePreset)=>void;onDate:(key:"from"|"to",value:string)=>void;
 onBranch:(id:string)=>void;onRefresh:()=>void;invalid:boolean;loading:boolean;branches:{items?:Branch[];loading:boolean;error?:string};
}){
 return <section className="dash-filters" aria-label="Filtros del dashboard">
 <div className="dash-presets">{([["today","Hoy"],["week","Últimos 7 días"],["fortnight","Últimos 14 días"],["month","Últimos 30 días"]] as const).map(([id,label])=><button type="button" key={id} aria-pressed={value.preset===id} onClick={()=>onPreset(id)}>{label}</button>)}</div>
 <div className="dash-filter-fields"><div className="dash-date-fields"><label className="dash-range-toggle"><input type="checkbox" checked={value.preset==="custom"} onChange={e=>onPreset(e.target.checked?"custom":"today")}/>Usar rango de fechas</label>
 {(["from","to"] as const).map(key=><label key={key}><span className="sr-only">{key==="from"?"Desde":"Hasta"}</span><input type="date" aria-label={key==="from"?"Desde":"Hasta"} value={value[key]} max={today} disabled={value.preset!=="custom"} onChange={e=>onDate(key,e.target.value)}/></label>)}</div>
 <div className="dash-filter-actions"><label className="dash-branch"><span className="sr-only">Sucursal</span><select aria-label="Sucursal" disabled={!admin||branches.loading} value={value.branchId??""} onChange={e=>onBranch(e.target.value)}><option value="">{admin?"Todas las sucursales":assignedBranchName??"Nombre de sucursal no disponible"}</option>{branches.items?.map(branch=><option key={branch.id} value={branch.id}>{branch.name}</option>)}</select></label><button type="button" className="dash-refresh" disabled={invalid||loading} onClick={onRefresh}><RefreshCw size={15} className={loading?"dash-spinning":""}/>Actualizar</button></div></div>
 {branches.error&&admin&&<p role="status" className="dash-filter-error">{branches.error}</p>}{invalid&&<p role="alert" className="dash-filter-error">Selecciona un rango válido de hasta 366 días, sin fechas futuras.</p>}</section>;
}
