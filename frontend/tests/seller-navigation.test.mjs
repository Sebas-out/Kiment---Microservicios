import {test} from 'node:test';
import assert from 'node:assert/strict';
import {sourceModule} from './users-test-loader.mjs';
const {navigationFor}=await import(await sourceModule('src/features/navigation/config.ts'));
function profile(role,extra=[]){return {user:{enabled:true,role},permissions:['SALE_CREATE','SALE_READ','INVOICE_READ','PRODUCT_READ','STOCK_READ',...extra]};}
test('pure sellers keep POS and history without catalog and stock management menus',()=>{
 const nav=navigationFor(profile('VENTAS'));const groups=nav.map(g=>g.id);const items=nav.flatMap(g=>g.items.map(i=>i.id));
 assert.ok(items.includes('ventas'));assert.ok(items.includes('historial-ventas'));assert.ok(items.includes('comprobantes'));
 assert.ok(!groups.includes('catalogo'));assert.ok(!groups.includes('inventario'));
});
test('hybrid roles and explicitly delegated warehouse capabilities retain catalog',()=>{
 for(const user of [profile('VENTAS_ALMACEN'),profile('VENTAS',['CATEGORY_WRITE'])])assert.ok(navigationFor(user).some(g=>g.id==='catalogo'));
});
