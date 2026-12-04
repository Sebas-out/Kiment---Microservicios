export type FiscalReference={id:string;documentType:string;fullDocumentNumber:string;status:string;customerName?:string};
export function attachFiscalReference<T extends {id:string;documentType:string}>(sale:T,invoices:(FiscalReference&{saleId?:string})[]){
 const linked=invoices.filter(i=>(!i.saleId||i.saleId===sale.id)&&i.status!=="REJECTED");
 const fiscal=linked.find(i=>i.status!=="VOIDED")??linked[0];
 return fiscal?{...sale,fiscalDocumentType:fiscal.documentType,fiscalDocumentNumber:fiscal.fullDocumentNumber,fiscalInvoiceId:fiscal.id,fiscalCustomerName:fiscal.customerName}:sale;
}
