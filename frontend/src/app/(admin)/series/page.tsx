import {RemoteSeries} from "@/features/ms03/settings";
import "@/features/ms03/ms03.css";
import {requireSession} from "@/lib/auth/current-session";
import {SessionProblem} from "@/components/admin/session-problem";
import {BillingSeries} from "@/features/billing/series";
import "@/features/sales/pos.css";
import "@/features/billing/series.css";
export const metadata={title:"Series | KIMENTS"};
export default async function SeriesPage(){const session=await requireSession();if(session.state!=="authenticated")return <SessionProblem embedded forbidden={session.state==="forbidden"}/>;if(session.profile.user.role!=="ADMIN")return <h2>No tienes acceso a Series</h2>;if(!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"))return <RemoteSeries/>;return <BillingSeries accountId={session.profile.user.id} demo={process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1"}/>;}
