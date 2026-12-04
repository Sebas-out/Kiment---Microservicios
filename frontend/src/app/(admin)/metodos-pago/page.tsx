import {RemotePayments} from "@/features/ms03/settings";
import "@/features/ms03/ms03.css";
import {requireSession} from "@/lib/auth/current-session";
import {SessionProblem} from "@/components/admin/session-problem";
import {PaymentMethods} from "@/features/payments/payment-methods";
import "@/features/sales/pos.css";
import "@/features/payments/payments.css";
export const metadata={title:"Métodos de pago | KIMENTS"};
export default async function PaymentMethodsPage(){
 const session=await requireSession();
 if(session.state!=="authenticated")return <SessionProblem embedded forbidden={session.state==="forbidden"}/>;
 if(session.profile.user.role!=="ADMIN")return <h2>No tienes acceso a Métodos de pago</h2>;
 if(!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"))return <RemotePayments canReadBranches={session.profile.permissions.includes("BRANCH_READ")} assignedBranchId={session.profile.user.branchId}/>;return <PaymentMethods key={session.profile.user.id} accountId={session.profile.user.id} canReadBranches={session.profile.permissions.includes("BRANCH_READ")} assignedBranchId={session.profile.user.branchId}/>;
}
