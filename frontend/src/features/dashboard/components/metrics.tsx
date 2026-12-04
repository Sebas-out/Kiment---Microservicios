import {Banknote,ShoppingBag,CreditCard,Package,TriangleAlert,Trash2,Layers,ClipboardList} from "lucide-react";
import type {DashboardData} from "../types";
import {formatMoney,formatCount} from "../filters";
export function Metrics({totals,loading}:{totals?:DashboardData["totals"];loading:boolean}){
 const items=[
 ["Ventas del filtro","sales",Banknote,true],["Ventas del mes actual","month",ShoppingBag,true],["Ventas del mes anterior","previousMonth",CreditCard,true],["Comprobantes emitidos","count",ClipboardList,false],
 ["Comprobantes anulados","cancelledCount",TriangleAlert,false],["Monto anulado","cancelledAmount",Trash2,true],["Unidades vendidas","products",Package,false],["Variantes vendidas","variants",Layers,false]
 ] as const;
 return <div className="dash-metrics">{items.map(([label,key,Icon,money])=><section className="admin-card dash-metric" key={key}><div><h3>{label}</h3><span className="dash-metric-icon"><Icon size={18}/></span></div><p>{loading?<span className="dash-skeleton" aria-label="Cargando"/>:!totals?"—":money?formatMoney(totals[key]):formatCount(totals[key])}</p></section>)}</div>;
}
