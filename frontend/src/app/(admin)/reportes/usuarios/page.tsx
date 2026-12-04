import {requireSession} from "@/lib/auth/current-session";
import {SessionProblem} from "@/components/admin/session-problem";
import {UsersReport} from "@/features/reports/users/users-report";
import {limaDate} from "@/features/dashboard/filters";
export const metadata={title:"Reporte de Usuarios | KIMENTS"};
export default async function UsersReportPage(){const session=await requireSession();if(session.state!=="authenticated")return <SessionProblem embedded forbidden={session.state==="forbidden"}/>;if(!session.profile.permissions.includes("REPORT_READ"))return <h2>No tienes acceso al Reporte de Usuarios</h2>;return <UsersReport key={session.profile.user.id} today={limaDate()} admin={session.profile.user.role==="ADMIN"&&session.profile.permissions.includes("BRANCH_READ")}/>;}
