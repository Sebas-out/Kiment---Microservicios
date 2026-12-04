import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import ts from 'typescript';
const actor='ac4e9199-01ba-4ee0-98d6-fa7e10001fe4';
const own='94d52e8e-7845-4e13-ae38-46bcdf8df065';
const profile={user:{id:own,firstName:'Cristian',lastName:'Bacilio',role:'ALMACEN',branchId:'branch'},permissions:['MOVEMENT_READ']};
async function load(backend){
 let source=await readFile(new URL('../src/features/ms03/display-names.ts',import.meta.url),'utf8');
 source=source.replace('import "server-only";','').replace('import {backendFetch,getProfile} from "@/lib/auth/backend";','const backendFetch=globalThis.__movementNameBackend;');
 globalThis.__movementNameBackend=backend;
 const compiled=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
 return (await import('data:text/javascript;base64,'+Buffer.from(compiled+'\n//'+Math.random()).toString('base64'))).enrichDisplayNames;
}
test('warehouse history resolves other authors in one bounded name-only request',async()=>{
 const calls=[];const enrich=await load(async(path,options)=>{calls.push({path,options});return Response.json([{id:actor,name:'Bryan Salazar'}]);});
 const payload={content:[{actorUserId:actor,userName:'Usuario '+actor},{actorUserId:actor,userName:'Usuario '+actor},{actorUserId:own,userName:'Usuario '+own},{actorUserId:actor,userName:'Nombre histórico'}]};
 const result=await enrich(payload,'caller-token',profile);
 assert.equal(result.content[0].userName,'Bryan Salazar');assert.equal(result.content[1].userName,'Bryan Salazar');assert.equal(result.content[2].userName,'Cristian Bacilio');assert.equal(result.content[3].userName,'Nombre histórico');assert.equal(calls.length,1);assert.equal(calls[0].path,'users/display-names');assert.deepEqual(JSON.parse(calls[0].options.body),{ids:[actor]});assert.equal(calls[0].options.headers.Authorization,'Bearer caller-token');assert.equal(payload.content[0].userName,'Usuario '+actor);
});
test('unavailable users have a readable fallback and permissions stay restricted',async()=>{
 const enrich=await load(async()=>{throw Error('offline');});
 assert.equal((await enrich([{actorUserId:actor,userName:'Usuario '+actor}],'token',profile))[0].userName,'Usuario no disponible');
});
