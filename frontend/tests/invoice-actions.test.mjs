import {test} from "node:test";
import assert from "node:assert/strict";
import {invoiceVoidUnavailable,invoiceRoutePermission,invoiceCancellationUnavailable} from "../src/features/ms03/invoice-actions.ts";
test("Only accepted real invoices with void permission can request a SUNAT void",()=>{
 const invoice={documentType:"FACTURA",status:"ACCEPTED",simulated:false};
 assert.equal(invoiceVoidUnavailable(invoice,true),"");
 for(const patch of [{documentType:"OTHER"},{status:"PENDING"},{status:"VOID_PENDING"},{status:"VOIDED"},{simulated:true}])assert.notEqual(invoiceVoidUnavailable({...invoice,...patch},true),"");
 assert.notEqual(invoiceVoidUnavailable(invoice,false),"");
 assert.equal(invoiceVoidUnavailable({...invoice,documentType:"BOLETA"},true),"");
});
test("Billing BFF grants only the specific void mutation and keeps invoice reads protected",()=>{
 const path="invoices/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa/void";
 assert.equal(invoiceRoutePermission(path,"POST","VENTAS",["INVOICE_READ"]),false);
 assert.equal(invoiceRoutePermission(path,"POST","VENTAS",["INVOICE_VOID"]),true);
 assert.equal(invoiceRoutePermission(path,"POST","ADMIN",[]),true);
 assert.equal(invoiceRoutePermission(path,"GET","ADMIN",["INVOICE_READ"]),false);
 assert.equal(invoiceRoutePermission("invoices/register","POST","ADMIN",[]),false);
 assert.equal(invoiceRoutePermission("invoices/register","GET","VENTAS",["INVOICE_READ"]),true);
 assert.equal(invoiceRoutePermission("invoices/register","GET","VENTAS",[]),false);
});

test("Commercial cancellation can finish an already voided receipt but cannot touch unresolved emissions",()=>{
 const invoice={documentType:"BOLETA",status:"VOIDED",simulated:false};
 assert.equal(invoiceCancellationUnavailable(invoice,true),"");
 assert.notEqual(invoiceCancellationUnavailable(invoice,false),"");
 assert.notEqual(invoiceCancellationUnavailable({...invoice,status:"PENDING"},true),"");
});
