import {RemoteHistory} from "@/features/ms03/history";
import "@/features/ms03/ms03.css";
import {demoCustomers} from "@/features/customers/demo";
import {requireSession} from "@/lib/auth/current-session";
import {SessionProblem} from "@/components/admin/session-problem";
import {SalesHistory} from "@/features/sales-history/history";
import "@/features/sales/pos.css";
import "@/features/sales-history/history.css";
export const metadata={title:"Detalle de comprobante | KIMENTS"};
export default async function SaleDetailPage({params}:{params:Promise<{id:string}>}){const {id}=await params;const session=await requireSession();if(session.state!=="authenticated")return <SessionProblem embedded forbidden={session.state==="forbidden"}/>;if(!session.profile.permissions.some(p=>p==="SALE_CREATE"||p==="SALE_READ"))return <h2>No tienes acceso al Historial de ventas</h2>;if(!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"))return <RemoteHistory canCreateInvoice={session.profile.permissions.includes("INVOICE_CREATE")} canEditCustomer={session.profile.permissions.includes("CUSTOMER_WRITE")} canReadUsers={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("USER_READ")} initialId={id} canCancel={session.profile.user.role==="ADMIN"||session.profile.permissions.includes("SALE_CANCEL")} canCorrect={session.profile.user.role==="ADMIN"||session.profile.permissions.includes("PAYMENT_CORRECT")} canReadBranches={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("BRANCH_READ")} assignedBranchId={session.profile.user.branchId}/>;return <SalesHistory demoCustomers={demoCustomers()} initialId={id} accountId={session.profile.user.id} actor={session.profile.user.firstName+" "+session.profile.user.lastName} demo={process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"}/>;}
