import {test} from 'node:test';
import assert from 'node:assert/strict';
import {attachFiscalReference} from '../src/features/ms03/fiscal-history.ts';
const sale={id:'sale-1',documentType:'NOTA_DE_VENTA',documentNumber:'NV01-00000017',total:140};
test('converted history highlights fiscal document while preserving the original note',()=>{
 const row=attachFiscalReference(sale,[{id:'inv-1',saleId:'sale-1',documentType:'BOLETA',fullDocumentNumber:'B001-00000006',status:'ACCEPTED',customerName:'Cliente fiscal'}]);
 assert.equal(row.fiscalDocumentType,'BOLETA');assert.equal(row.fiscalDocumentNumber,'B001-00000006');assert.equal(row.documentNumber,'NV01-00000017');assert.equal(row.total,140);assert.equal(sale.fiscalDocumentNumber,undefined);
});
test('rejects unrelated or rejected invoices and prefers the active replacement',()=>{
 const invoice={id:'old',saleId:'sale-1',documentType:'BOLETA',fullDocumentNumber:'B001-1',status:'VOIDED'};
 assert.equal(attachFiscalReference(sale,[{...invoice,saleId:'other'}]),sale);
 assert.equal(attachFiscalReference(sale,[{...invoice,status:'REJECTED'}]),sale);
 const row=attachFiscalReference(sale,[invoice,{...invoice,id:'new',documentType:'FACTURA',fullDocumentNumber:'F001-2',status:'PENDING'}]);
 assert.equal(row.fiscalDocumentType,'FACTURA');assert.equal(row.fiscalInvoiceId,'new');
});
