import {
  LayoutDashboard, ShoppingCart, FileText, UsersRound, History, FileClock, Files,
  Package, Layers3, Tag, Palette, Boxes, ArrowLeftRight, ChartNoAxesCombined,
  ListOrdered, Users, Building2, Settings2, CreditCard, CircleUserRound, type LucideIcon,
} from "lucide-react";
import { canReadUsers, type AuthProfile, type Role } from "../auth/contracts";

type Permission = "SALE_READ" | "QUOTATION_READ" | "SALE_CREATE" | "QUOTATION_CREATE" | "CUSTOMER_READ" | "INVOICE_READ" |
  "PRODUCT_READ" | "CATEGORY_WRITE" | "VARIANT_WRITE" | "STOCK_READ" | "MOVEMENT_READ" | "REPORT_READ" | "STOCK_REPORT_READ" | "USER_READ" | "BRANCH_READ";
export type NavigationItem = {
  id: string; label: string; icon: LucideIcon; href?: "/reportes/clientes" | "/reportes/productos" | "/reportes/usuarios" | "/comprobantes" | "/empresa" | "/series" | "/reportes/ventas" | "/cotizaciones" | "/historial-cotizaciones" | "/historial-ventas" | "/metodos-pago" | "/clientes" | "/ventas" | "/dashboard" | "/usuarios" | "/sucursales" | "/mi-cuenta" | "/productos" | "/categorias" | "/tallas" | "/colores" | "/movimientos" | "/traspasos";
  permission?: Permission; anyPermission?: readonly Permission[]; roles?: readonly Role[];
};
export type NavigationGroup = { id: string; label: string; items: readonly NavigationItem[] };

export const navigation: readonly NavigationGroup[] = [
  { id: "principal", label: "Principal", items: [
    { id: "dashboard", label: "Dashboard", icon: LayoutDashboard, href: "/dashboard" },
  ] },
  { id: "operaciones", label: "Operaciones", items: [
    { id: "ventas", label: "Ventas POS", icon: ShoppingCart, href: "/ventas", permission: "SALE_CREATE" },
    { id: "cotizaciones", label: "Cotizaciones", icon: FileText, href: "/cotizaciones", permission: "QUOTATION_CREATE" },
    { id: "clientes", label: "Clientes", icon: UsersRound, href: "/clientes", permission: "CUSTOMER_READ" },
  ] },
  { id: "historial", label: "Historial", items: [
    { id: "historial-ventas", label: "Historial de ventas", icon: History, href: "/historial-ventas", anyPermission: ["SALE_READ", "SALE_CREATE"] },
    { id: "historial-cotizaciones", label: "Historial de cotizaciones", icon: FileClock, href: "/historial-cotizaciones", anyPermission: ["QUOTATION_READ", "QUOTATION_CREATE"] },
  ] },
  { id: "facturacion", label: "Facturación", items: [
    { id: "comprobantes", label: "Comprobantes", href: "/comprobantes", icon: Files, permission: "INVOICE_READ" },
    { id: "nota-credito", label: "Nota de crédito", icon: FileText, roles: ["ADMIN"] },
    { id: "series", label: "Series", icon: ListOrdered, href: "/series", roles: ["ADMIN"] },
  ] },
  { id: "catalogo", label: "Catálogo", items: [
    { id: "productos", label: "Productos", icon: Package, href: "/productos", permission: "PRODUCT_READ" },
    { id: "categorias", label: "Categorías", icon: Layers3, href: "/categorias", anyPermission: ["PRODUCT_READ", "CATEGORY_WRITE"] },
    { id: "tallas", label: "Tallas", icon: Tag, href: "/tallas", anyPermission: ["PRODUCT_READ", "VARIANT_WRITE"] },
    { id: "colores", label: "Colores", icon: Palette, href: "/colores", anyPermission: ["PRODUCT_READ", "VARIANT_WRITE"] },
  ] },
  { id: "inventario", label: "Stock", items: [
    { id: "movimientos", label: "Movimientos", icon: Boxes, href: "/movimientos", permission: "MOVEMENT_READ" },
    { id: "traspasos", label: "Traspasos", icon: ArrowLeftRight, href: "/traspasos", permission: "STOCK_READ" },
  ] },
  { id: "reportes", label: "Reportes", items: [
    { id: "reportes", label: "Ventas", icon: ChartNoAxesCombined, href: "/reportes/ventas", permission: "REPORT_READ" },
    { id: "reporte-productos", label: "Productos", icon: Package, href: "/reportes/productos", permission: "REPORT_READ" },
    { id: "reporte-clientes", label: "Clientes", icon: UsersRound, href: "/reportes/clientes", permission: "REPORT_READ" },
    { id: "reporte-usuarios", label: "Usuarios", icon: UsersRound, href: "/reportes/usuarios", permission: "REPORT_READ" },
  ] },
  { id: "administracion", label: "Administración", items: [
    { id: "usuarios", label: "Usuarios", icon: Users, href: "/usuarios", permission: "USER_READ", roles: ["ADMIN"] },
    { id: "sucursales", label: "Sucursales", icon: Building2, href: "/sucursales", permission: "BRANCH_READ", roles: ["ADMIN"] },
  ] },
  { id: "configuracion", label: "Configuración", items: [
    { id: "empresa", label: "Empresa", icon: Settings2, href: "/empresa", roles: ["ADMIN"] },
    { id: "metodos-pago", label: "Métodos de pago", icon: CreditCard, href: "/metodos-pago", roles: ["ADMIN"] },
    { id: "mi-cuenta", label: "Mi cuenta", icon: CircleUserRound, href: "/mi-cuenta" },
  ] },
];

export function navigationFor(profile: AuthProfile): NavigationGroup[] {
  if (!profile.user.enabled) return [];
  const warehouse = profile.user.role !== "VENTAS" || ["PRODUCT_WRITE", "STOCK_ADJUST", "MOVEMENT_READ", "CATEGORY_WRITE", "VARIANT_WRITE"].some(p => profile.permissions.includes(p));
  return navigation.filter(group => warehouse || !["catalogo", "inventario"].includes(group.id)).map(group => ({ ...group, items: group.items.filter(item => {
    if (item.href === "/usuarios") return canReadUsers(profile);
    return (!item.roles || item.roles.includes(profile.user.role)) &&
      (!item.permission || profile.permissions.includes(item.permission)) &&
      (!item.anyPermission || item.anyPermission.some(permission => profile.permissions.includes(permission)));
  }) })).filter(group => group.items.length > 0);
}

// Pass only identifiers to the client. Lucide component functions stay in its module.
export function allowedNavigationIds(profile: AuthProfile): string[] {
  return navigationFor(profile).flatMap(group => group.items.map(item => item.id));
}
