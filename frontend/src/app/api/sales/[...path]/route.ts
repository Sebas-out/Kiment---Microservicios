import {enrichFiscalHistory} from "@/features/ms03/fiscal-history-server";
import {enrichDisplayNames} from "@/features/ms03/display-names";
import {NextRequest} from "next/server";
import {AuthError,getProfile} from "@/lib/auth/backend";
import {accessToken,checkOrigin,failure,json} from "@/lib/auth/session";
import {readAccountBody,privateHeaders} from "@/features/account/server";
const id="[0-9a-fA-F-]{36}";
function rule(method:string,path:string):{admin?:boolean;permissions?:string[]}|null{
 if(/^sales\/[0-9a-f-]{36}\/cancellation(?:\/continue)?$/i.test(path))return {permissions:method==="GET"?["SALE_READ","SALE_CREATE","SALE_CANCEL"]:["SALE_CANCEL"],admin:method!=="GET"};
 if(method==="GET"&&["reports/sales/dashboard","reports/sales/excel"].includes(path))return {permissions:["REPORT_READ","SALE_READ","SALE_CREATE"]};
 const is=(pattern:string)=>new RegExp("^"+pattern+"$").test(path);
 if(method==="GET"&&is("customers/generic|payment-methods(?:/"+id+"(?:/accounts)?)?|numbering/series(?:/"+id+")?|pos/payment-options"))return {};
 if(is("customers(?:/quick|/"+id+"(?:/status|/purchase-summary|/sales)?)?"))return {permissions:[method==="GET"?"CUSTOMER_READ":"CUSTOMER_WRITE"]};
 if(is("payment-methods(?:/"+id+"(?:/status|/accounts(?:/"+id+")?)?)?"))return {admin:true};
 if(is("branches/"+id+"/payment-method-settings"))return method==="GET"?{permissions:["PAYMENT_READ"],admin:true}:{admin:true};
 if(is("numbering/series(?:/"+id+"(?:/status)?)?"))return {admin:true};
 if(is("reports/sales/(?:customers|users|dashboard|summary|daily|by-document-type|by-status|by-branch|excel)")&&method==="GET")return {permissions:["REPORT_READ"]};
 if(method==="GET"&&is("sales/"+id+"/fiscal-status"))return {permissions:["INVOICE_READ"]};
 if(method==="POST"&&is("sales/"+id+"/convert-fiscal"))return {permissions:["INVOICE_CREATE"]};
 if(is("sales/preview")&&method==="POST")return {permissions:["SALE_CREATE"]};
 if(is("sales(?:/"+id+"(?:/confirm|/cancel|/operation-status|/payments(?:/"+id+"/corrections)?|/documents/pdf)?)?")){
  if(path.endsWith("/cancel"))return {permissions:["SALE_CANCEL"],admin:true};
  if(path.endsWith("/corrections"))return {permissions:["PAYMENT_CORRECT"],admin:true};
  return {permissions:method==="GET"?["SALE_READ","SALE_CREATE"]:["SALE_CREATE"]};}
 if(is("quotations(?:/"+id+"(?:/convert-to-sale|/documents/pdf)?)?"))return {permissions:method==="GET"?["QUOTATION_READ","QUOTATION_CREATE"]:["QUOTATION_CREATE"]};
 return null;
}
async function handle(request:NextRequest,context:{params:Promise<{path:string[]}>}){try{if(request.method!=="GET")checkOrigin(request);const path=(await context.params).path.join("/");const allowed=rule(request.method,path);if(!allowed)return json({error:"Operación de Ventas no disponible."},404);const token=await accessToken();if(!token)throw new AuthError(401,"Tu sesión expiró.");const profile=await getProfile(token);const admin=profile.user.role==="ADMIN";if(allowed.admin&&!allowed.permissions&&!admin||allowed.permissions&&!profile.permissions.some(p=>allowed.permissions!.includes(p))&&!(allowed.admin&&admin))throw new AuthError(403,"No tienes permiso para esta operación.");if(path.endsWith("/convert-to-sale")&&!profile.permissions.includes("SALE_CREATE"))throw new AuthError(403,"No tienes permiso para registrar ventas.");
 const base=new URL(process.env.SALES_API_URL??"http://localhost:8083");if(!["http:","https:"].includes(base.protocol)||base.username||base.password||base.search||base.hash)throw Error("Configuración inválida");if(process.env.NODE_ENV==="production"&&base.protocol!=="https:"&&!["localhost","127.0.0.1","[::1]"].includes(base.hostname))throw Error("HTTPS requerido");const url=new URL("/api/v1/"+path,base);url.search=request.nextUrl.search;const headers=new Headers({Authorization:"Bearer "+token,"X-Correlation-Id":crypto.randomUUID()});const key=request.headers.get("Idempotency-Key");if(key){if(!/^[a-zA-Z0-9-]{1,100}$/.test(key))return json({error:"Clave de operación inválida."},400);headers.set("Idempotency-Key",key);}let body:string|undefined;if(request.method!=="GET"){const bytes=await readAccountBody(request,256*1024);if(bytes.byteLength){try{body=JSON.stringify(JSON.parse(new TextDecoder().decode(bytes)));}catch{return json({error:"JSON inválido."},400);}}headers.set("Content-Type","application/json");}
 let response:Response;try{response=await fetch(url,{method:request.method,headers,body,cache:"no-store",redirect:"error",signal:AbortSignal.timeout(35000)});}catch{return json({error:"No se pudo conectar con Ventas y Clientes (8083). Una operación enviada puede seguir pendiente; consulta su estado.",code:"MS03_UNAVAILABLE"},503);}if(!response.ok){const p=await response.json().catch(()=>({}));return json({detail:p.detail??p.message??"No se pudo completar la operación.",code:p.code,correlationId:p.correlationId,fieldErrors:p.fieldErrors,...(["MULTIPLE_CUSTOMERS_WITH_PHONE","INACTIVE_QUICK_CUSTOMER_EXISTS"].includes(p.code)?{normalizedPhone:p.normalizedPhone,candidates:p.candidates,existingCustomer:p.existingCustomer}:{})},response.status);}if(response.status===204)return new Response(null,{status:204,headers:privateHeaders});const type=response.headers.get("Content-Type")??"";if(type.includes("application/pdf")||type.includes("spreadsheetml"))return new Response(response.body,{headers:{...privateHeaders,"Content-Type":type,"Content-Disposition":type.includes("pdf")?'inline; filename="documento.pdf"':'attachment; filename="ventas.xlsx"'}});let data=await response.json();if(request.method==="GET"&&/^sales(?:\/[0-9a-f-]{36})?$/.test(path)&&profile.permissions.includes("INVOICE_READ"))data=await enrichFiscalHistory(data,token);if(path==="reports/sales/users")return json({...data,users:await enrichDisplayNames(data.users,token,profile)},response.status);return json(request.method==="GET"&&/^(sales|quotations)(\/|$)/.test(path)?await enrichDisplayNames(data,token,profile):data,response.status);
 }catch(error){return failure(error);}}
export const GET=handle;export const POST=handle;export const PATCH=handle;export const PUT=handle;export const DELETE=handle;
