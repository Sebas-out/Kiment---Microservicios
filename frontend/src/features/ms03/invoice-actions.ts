export type FiscalActionInvoice = {documentType:string;status:string;simulated:boolean};
export function invoiceVoidUnavailable(invoice:FiscalActionInvoice,canVoid:boolean):string {
 if(!canVoid)return "No tienes permiso para solicitar una baja.";
 if(invoice.simulated)return "Este comprobante es simulado y no fue enviado a SUNAT.";
 if(!["FACTURA","BOLETA"].includes(invoice.documentType))return "Tipo de comprobante no admitido.";
 if(!["ACCEPTED","ACCEPTED_WITH_OBSERVATIONS"].includes(invoice.status))return "Solo puedes solicitar la baja de un comprobante aceptado.";
 return "";
}
export function invoiceRoutePermission(path:string,method:string,role:string,permissions:string[]):boolean {
 if(/^invoices\/[0-9a-f-]{36}\/void$/i.test(path))return method==="POST"&&(role==="ADMIN"||permissions.includes("INVOICE_VOID"));
 return method==="GET"&&permissions.includes("INVOICE_READ");
}

export function invoiceCancellationUnavailable(invoice:FiscalActionInvoice,canCancel:boolean):string {
 if(!canCancel)return "No tienes permiso para cancelar ventas y devolver mercadería.";
 if(!["FACTURA","BOLETA"].includes(invoice.documentType))return "Tipo de comprobante no admitido.";
 if(!["ACCEPTED","ACCEPTED_WITH_OBSERVATIONS","VOID_PENDING","VOIDED"].includes(invoice.status))return "Resuelve primero el estado fiscal del comprobante.";
 return "";
}
