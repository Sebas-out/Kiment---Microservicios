import "@/features/ms03/invoices.css";
import "@/features/sales/pos.css";
import {Invoices} from "@/features/ms03/invoices";
import {requireSession} from "@/lib/auth/current-session";
import {SessionProblem} from "@/components/admin/session-problem";
import "@/features/sales-history/history.css";
import "@/features/ms03/ms03.css";
export const metadata={title:"Comprobantes | KIMENTS"};
export default async function Page(){const session=await requireSession();if(session.state!=="authenticated")return <SessionProblem embedded forbidden={session.state==="forbidden"}/>;if(!session.profile.permissions.includes("INVOICE_READ"))return <h2>No tienes acceso a comprobantes</h2>;return <Invoices canCancel={session.profile.user.role==="ADMIN"||session.profile.permissions.includes("SALE_CANCEL")} canVoid={session.profile.user.role==="ADMIN"||session.profile.permissions.includes("INVOICE_VOID")} canReadUsers={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("USER_READ")} canReadBranches={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("BRANCH_READ")} assignedBranchId={session.profile.user.branchId}/>;}
