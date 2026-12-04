import {Pos} from "@/features/sales/pos";
import "@/features/ms03/ms03.css";
import {requireSession} from "@/lib/auth/current-session";
import {SessionProblem} from "@/components/admin/session-problem";
import {demoCustomers} from "@/features/customers/demo";
import {QuotationEditor} from "@/features/quotations/editor";
import "@/features/sales/pos.css";
import "@/features/customers/customers.css";
import "@/features/payments/payments.css";
import "@/features/sales-history/history.css";
import "@/features/quotations/quotations.css";
export const metadata={title:"Editar Cotización | KIMENTS"};
export default async function EditQuotationPage({params}:{params:Promise<{id:string}>}){const {id}=await params;const session=await requireSession();if(session.state!=="authenticated")return <SessionProblem embedded forbidden={session.state==="forbidden"}/>;if(!session.profile.permissions.some(p=>p==="QUOTATION_CREATE"||p==="SALE_CREATE")||!session.profile.permissions.includes("PRODUCT_READ"))return <h2>No tienes acceso a Cotizaciones</h2>;if(!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1")&&!session.profile.permissions.some(p=>p==="QUOTATION_CREATE"))return <h2>No tienes acceso a Cotizaciones</h2>;if(!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"))return <Pos realMode quotationMode quotationId={id} key={id} accountId={session.profile.user.id} seller={session.profile.user.firstName+" "+session.profile.user.lastName} canReadBranches={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("BRANCH_READ")} assignedBranchId={session.profile.user.branchId}/>;return <QuotationEditor accountId={session.profile.user.id} seller={session.profile.user.firstName+" "+session.profile.user.lastName} canReadBranches={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("BRANCH_READ")} assignedBranchId={session.profile.user.branchId} demoCustomers={demoCustomers()} quotationId={id}/>;}
