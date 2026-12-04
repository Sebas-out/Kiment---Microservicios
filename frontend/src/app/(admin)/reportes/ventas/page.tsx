import {requireSession} from "@/lib/auth/current-session";
import {SessionProblem} from "@/components/admin/session-problem";
import {SalesReport} from "@/features/reports/sales-report";
import "@/features/sales/pos.css";
import "@/features/reports/reports.css";
export const metadata={title:"Reporte de Ventas | KIMENTS"};
export default async function SalesReportPage(){
 const session=await requireSession();
 if(session.state!=="authenticated")return <SessionProblem embedded forbidden={session.state==="forbidden"}/>;
 if(!session.profile.permissions.includes("REPORT_READ")&&!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"&&session.profile.permissions.includes("SALE_CREATE")))return <h2>No tienes acceso al Reporte de Ventas</h2>;
 return <SalesReport realMode={!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1")} key={session.profile.user.id} accountId={session.profile.user.id} demo={process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"} canReadBranches={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("BRANCH_READ")} assignedBranchId={session.profile.user.branchId}/>;
}
