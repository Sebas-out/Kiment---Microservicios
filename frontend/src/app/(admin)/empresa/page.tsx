import {requireSession} from "@/lib/auth/current-session";
import {SessionProblem} from "@/components/admin/session-problem";
import {CompanySettings} from "@/features/company/company";
import "@/features/sales/pos.css";
import "@/features/company/company.css";
export const metadata={title:"Configuración de Empresa | KIMENTS"};
export default async function CompanyPage(){const session=await requireSession();if(session.state!=="authenticated")return <SessionProblem embedded forbidden={session.state==="forbidden"}/>;if(session.profile.user.role!=="ADMIN")return <h2>No tienes acceso a Configuración de Empresa</h2>;return <CompanySettings key={session.profile.user.id} accountId={session.profile.user.id} demo={process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"}/>;}
