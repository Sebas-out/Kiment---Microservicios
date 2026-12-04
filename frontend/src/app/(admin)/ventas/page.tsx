import "@/features/ms03/ms03.css";
import "@/features/payments/payments.css";
import {demoCustomers} from "@/features/customers/demo";
import { requireSession } from "@/lib/auth/current-session";
import { SessionProblem } from "@/components/admin/session-problem";
import { Pos } from "@/features/sales/pos";
import "@/features/sales/pos.css";
export const metadata = { title: "Ventas POS | KIMENTS" };
export default async function SalesPage() {
  const session = await requireSession();
  if (session.state !== "authenticated") return <SessionProblem embedded forbidden={session.state === "forbidden"} />;
  if (!session.profile.permissions.includes("SALE_CREATE") || !session.profile.permissions.includes("PRODUCT_READ")) return <h2>No tienes acceso a Ventas POS</h2>;
  return <Pos realMode={!(process.env.NODE_ENV==="development"&&process.env.KIMENTS_LOCAL_DEMO==="1")} demoCustomers={demoCustomers()} accountId={session.profile.user.id} key={session.profile.user.id} canReadBranches={session.profile.user.role === "ADMIN" && session.profile.permissions.includes("BRANCH_READ")} assignedBranchId={session.profile.user.branchId} seller={session.profile.user.firstName + " " + session.profile.user.lastName} />;
}
