import {WarehouseDashboard} from "@/features/dashboard/components/warehouse-dashboard";
import { requireSession } from "@/lib/auth/current-session";
import { SessionProblem } from "@/components/admin/session-problem";
import type { Metadata } from "next";
import { Dashboard } from "@/features/dashboard/components/dashboard";
import { limaDate } from "@/features/dashboard/filters";
export const metadata: Metadata = { title: "Dashboard | KIMENTS POS" };
export default async function DashboardPage() {
  const session = await requireSession();
  if (session.state !== "authenticated") return <SessionProblem embedded forbidden={session.state === "forbidden"} />;
  if(session.profile.user.role==="ALMACEN")return <WarehouseDashboard branchName={session.profile.user.branchName??"Sucursal asignada"} canAdjust={session.profile.permissions.includes("STOCK_ADJUST")} canReadMovements={session.profile.permissions.includes("MOVEMENT_READ")}/>;
  return <Dashboard today={limaDate()} assignedBranchName={session.profile.user.branchName??undefined} admin={session.profile.user.role === "ADMIN"} inventory={session.profile.user.role !== "VENTAS"} />;
}
