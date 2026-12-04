import "server-only";
import {backendFetch,getProfile} from "@/lib/auth/backend";
type Profile=Awaited<ReturnType<typeof getProfile>>;
const uuid=/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;
// Read-only presentation enrichment. Preserve genuine historical snapshots.
export async function enrichDisplayNames(payload:unknown,token:string,profile:Profile){
 const lookups=new Map<string,Promise<string|undefined>>();
 const names=new Map<string,string>();
 if(profile.user.role!=="ADMIN"&&profile.permissions.includes("MOVEMENT_READ")){
  const ids=new Set<string>();
  function collect(value:unknown){
   if(Array.isArray(value)){value.forEach(collect);return;}
   if(!value||typeof value!=="object")return;
   const row=value as Record<string,unknown>;
   for(const [name,fields] of [["sellerName",["sellerId"]],["userName",["actorUserId","userId"]]] as const){
    if(typeof row[name]==="string"&&row[name]&&!uuid.test(row[name]))continue;
    for(const field of fields)if(typeof row[field]==="string"&&uuid.test(row[field]))ids.add(row[field]);
   }
   if(Array.isArray(row.content))collect(row.content);
  }
  collect(payload);const batch=[...ids].filter(id=>id!==profile.user.id);
  for(let start=0;start<batch.length;start+=100)try{
   const response=await backendFetch("users/display-names",{method:"POST",headers:{Authorization:"Bearer "+token},body:JSON.stringify({ids:batch.slice(start,start+100)})});
   if(response.ok){const rows=await response.json();if(Array.isArray(rows))for(const row of rows)if(typeof row.id==="string"&&typeof row.name==="string"&&batch.includes(row.id))names.set(row.id,row.name);}
  }catch{/* Keep the authorized history readable while Auth is unavailable. */}
 }

 function lookup(kind:"users"|"branches",id:string){const key=kind+id;if(!lookups.has(key))lookups.set(key,(async()=>{if(kind==="users"&&id===profile.user.id)return (profile.user.firstName+" "+profile.user.lastName).trim();
 if(kind==="users"&&names.has(id))return names.get(id);
 if(kind==="branches"&&id===profile.user.branchId&&profile.user.branchName)return profile.user.branchName;
 const allowed=profile.user.role==="ADMIN"&&profile.permissions.includes(kind==="users"?"USER_READ":"BRANCH_READ");if(!allowed)return undefined;
 try{const response=await backendFetch(kind+"/"+id,{headers:{Authorization:"Bearer "+token}});if(!response.ok)return undefined;const record=await response.json();return kind==="users"?[record.firstName,record.lastName].filter(Boolean).join(" ")||undefined:record.name as string|undefined;}catch{return undefined;}})());return lookups.get(key)!;}
 async function visit(value:unknown):Promise<unknown>{if(Array.isArray(value))return Promise.all(value.map(visit));if(!value||typeof value!=="object")return value;const row=value as Record<string,unknown>;const output={...row};
 const fields:[[string,string[],"users"|"branches"],...[string,string[],"users"|"branches"][]]=[["sellerName",["sellerId"],"users"],["userName",["actorUserId","userId"],"users"],["branchName",["branchId"],"branches"],["originBranchName",["originBranchId"],"branches"],["destinationBranchName",["destinationBranchId"],"branches"]];
 await Promise.all(fields.map(async([name,ids,kind])=>{const original=row[name];if(typeof original==="string"&&original&&!uuid.test(original))return;const id=ids.map(field=>row[field]).find(value=>typeof value==="string"&&uuid.test(value)) as string|undefined;if(!id)return;const resolved=await lookup(kind,id);if(resolved)output[name]=resolved;else if(kind==="users")output[name]="Usuario no disponible";}));
 if(Array.isArray(row.content))output.content=await visit(row.content);return output;}
 return visit(payload);
}
