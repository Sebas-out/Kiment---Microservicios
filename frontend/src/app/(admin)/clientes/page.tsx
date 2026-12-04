import {RemoteCustomers} from "@/features/ms03/customers";
import "@/features/ms03/ms03.css";
import {demoCustomers} from "@/features/customers/demo";
import { requireSession } from "@/lib/auth/current-session";
import { SessionProblem } from "@/components/admin/session-problem";
import { Customers } from "@/features/customers/customers";
import "@/features/sales/pos.css";
import "@/features/customers/customers.css";
import "@/features/customers/presentation.css";
export const metadata={title:"Clientes | KIMENTS"};
export default async function CustomersPage(){
 const session=await requireSession();
 if(session.state!=="authenticated")return <SessionProblem embedded forbidden={session.state==="forbidden"}/>;
 if(!session.profile.permissions.includes("CUSTOMER_READ"))return <h2>No tienes acceso a Clientes</h2>;
 if(!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"))return <RemoteCustomers canEdit={session.profile.permissions.includes("CUSTOMER_WRITE")}/>;return <Customers demoCustomers={demoCustomers()} key={session.profile.user.id} accountId={session.profile.user.id} actor={session.profile.user.firstName+" "+session.profile.user.lastName} canEdit={session.profile.permissions.includes("CUSTOMER_WRITE")}/>;
}
