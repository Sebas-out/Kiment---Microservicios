import {test} from 'node:test';
import assert from 'node:assert/strict';
import {catalogPermission} from '../src/features/products/catalog-operations.ts';
test('warehouse dashboard is a read operation protected by stock permission',()=>{
 assert.equal(catalogPermission('GET','stock/dashboard'),'STOCK_READ');
 assert.equal(catalogPermission('POST','stock/dashboard'),undefined);
});
