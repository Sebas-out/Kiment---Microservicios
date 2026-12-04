import { mapProduct, type RemoteVariant } from "@/features/products/catalog-api";
export type Product = ReturnType<typeof mapProduct>;
export type Variant = Product["variants"][number];
export type CartLine = { product: Product; variant: Variant; quantity: number; wholesale: boolean };
export type Customer = { enabled?: boolean; id: string; name: string; documentType: "DNI" | "RUC" | "CE" | "PASAPORTE" | "SIN_DOCUMENTO"; document: string; phone: string; email: string; address: string };
export const generic: Customer = { id: "generic", name: "Cliente Genérico", documentType: "SIN_DOCUMENTO", document: "", phone: "", email: "", address: "" };
export const documents = [{ id: "NOTA", label: "NOTA DE VENTA", detail: "Cliente genérico o identificado" }, { id: "BOLETA", label: "BOLETA", detail: "Selecciona un cliente identificado" }, { id: "FACTURA", label: "FACTURA", detail: "Cliente con RUC de 11 dígitos" }];
export const cents = (value: number | string) => Math.round(Number(value) * 100);
export const money = (value: number) => "S/ " + (value / 100).toFixed(2);
export const unitPrice = (line: CartLine) => cents(line.wholesale && line.variant.wholesalePrice != null ? line.variant.wholesalePrice : line.variant.price);
export const stock = (variant: Pick<RemoteVariant, "stockByBranch">, branch: string) => variant.stockByBranch?.[branch] ?? 0;
export const normalize = (value: string) => value.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLocaleLowerCase("es").trim();
export function validCustomer(customer: Customer | undefined, document: string) {
  if (!customer) return false;
  if (document === "NOTA") return true;
  if (customer.id === "generic" || !customer.name.trim()) return false;
  if (document === "FACTURA") return customer.documentType === "RUC" && /^\d{11}$/.test(customer.document) && !!customer.address.trim();
  return customer.documentType === "DNI" ? /^\d{8}$/.test(customer.document) : customer.documentType === "RUC" ? /^\d{11}$/.test(customer.document) : ["CE", "PASAPORTE"].includes(customer.documentType) && /^[A-Za-z0-9]{6,12}$/.test(customer.document);
}
