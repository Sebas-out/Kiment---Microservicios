import {RemoteHistory} from "@/features/ms03/history";
import "@/features/ms03/ms03.css";
import {requireSession} from "@/lib/auth/current-session";
import {SessionProblem} from "@/components/admin/session-problem";
import {demoCustomers} from "@/features/customers/demo";
import {QuotationHistory} from "@/features/quotations/history";
import "@/features/sales/pos.css";
import "@/features/customers/customers.css";
import "@/features/payments/payments.css";
import "@/features/sales-history/history.css";
import "@/features/quotations/quotations.css";
export const metadata={title:"Historial de Cotizaciones | KIMENTS"};
export default async function QuotationHistoryPage(){const session=await requireSession();if(session.state!=="authenticated")return <SessionProblem embedded forbidden={session.state==="forbidden"}/>;if(!session.profile.permissions.some(p=>p==="QUOTATION_CREATE"||p==="QUOTATION_READ"))return <h2>No tienes acceso a Cotizaciones</h2>;if(!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1")&&!session.profile.permissions.some(p=>p==="QUOTATION_READ"||p==="QUOTATION_CREATE"))return <h2>No tienes acceso a Cotizaciones</h2>;if(!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"))return <RemoteHistory canCreateInvoice={session.profile.permissions.includes("INVOICE_CREATE")} canEditCustomer={session.profile.permissions.includes("CUSTOMER_WRITE")} canReadUsers={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("USER_READ")} kind="quotations" canConvert={session.profile.permissions.includes("SALE_CREATE")&&session.profile.permissions.includes("QUOTATION_CREATE")} canReadBranches={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("BRANCH_READ")} assignedBranchId={session.profile.user.branchId}/>;return <QuotationHistory canConvert={session.profile.permissions.includes("SALE_CREATE")} accountId={session.profile.user.id} actor={session.profile.user.firstName+" "+session.profile.user.lastName} canReadBranches={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("BRANCH_READ")} assignedBranchId={session.profile.user.branchId} demoCustomers={demoCustomers()} demo={process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"}/>;}
