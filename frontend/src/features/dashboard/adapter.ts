import type {DashboardFilters,DashboardResult,DashboardData,CriticalStock} from "./types";
import {restoreSession,sessionGeneration} from "@/features/auth/session-client";
async function get<T>(url:string,signal?:AbortSignal):Promise<T>{
 const generation=sessionGeneration();let response=await fetch(url,{signal,cache:"no-store",credentials:"same-origin"});
 if(response.status===401){await restoreSession(generation);response=await fetch(url,{signal,cache:"no-store",credentials:"same-origin"});}
 if(!response.ok){const problem=await response.json().catch(()=>({}));throw Error(problem.detail??problem.error??"No se pudo consultar el dashboard.");}
 return response.json() as Promise<T>;
}
export async function loadDashboard(filters:DashboardFilters,signal?:AbortSignal,inventory=true):Promise<DashboardResult>{
 const query=new URLSearchParams({from:filters.from,to:filters.to});if(filters.branchId)query.set("branchId",filters.branchId);
 const stockQuery=filters.branchId?"?"+new URLSearchParams({branchId:filters.branchId}):"";
 const [report,stock]=await Promise.allSettled([get<Omit<DashboardData,"stock">>("/api/sales/reports/sales/dashboard?"+query,signal),inventory?get<CriticalStock[]>("/api/catalog/stock/critical"+stockQuery,signal):Promise.resolve([] as CriticalStock[])]);
 signal?.throwIfAborted();if(report.status==="rejected")throw report.reason;
 return {status:"ready",data:{...report.value,stock:stock.status==="fulfilled"?stock.value:[]},stockError:stock.status==="rejected"?String(stock.reason?.message??"Stock no disponible"):undefined};
}
