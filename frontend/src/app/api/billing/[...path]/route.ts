import {enrichDisplayNames} from "@/features/ms03/display-names";
import {invoiceRoutePermission} from "@/features/ms03/invoice-actions";
import {billingRequestFormat} from "@/features/company/request-format";
import {NextRequest} from "next/server";
import {AuthError,getProfile} from "@/lib/auth/backend";
import {accessToken,checkOrigin,failure,json} from "@/lib/auth/session";
import {privateHeaders,readAccountBody} from "@/features/account/server";
async function handle(request:NextRequest,context:{params:Promise<{path:string[]}>}){
 try{
  const path=(await context.params).path.join("/");
  if(request.method!=="GET")checkOrigin(request,billingRequestFormat(path,request.method));
  if(!/^(branding(?:\/logo)?|company(?:\/logo)?|sunat\/(?:config(?:\/test)?|certificate)|fiscal-series(?:\/[0-9a-f-]{36}(?:\/status)?)?|branches\/[0-9a-f-]{36}\/fiscal-settings|invoices(?:\/(?:register|excel)|\/[0-9a-f-]{36}(?:\/(?:status|xml|cdr|pdf|ticket|recovery|void-status|void-cdr|void))?)?)$/i.test(path))return json({error:"Ruta no disponible"},404);
  const token=await accessToken();if(!token)throw new AuthError(401,"Tu sesión expiró.");
  const profile=await getProfile(token);
  const invoice=path.startsWith("invoices");
  const brandingRead=request.method==="GET"&&(path==="branding"||path==="branding/logo");
  const seriesRead=request.method==="GET"&&path==="fiscal-series"&&(profile.permissions.includes("INVOICE_READ")||profile.permissions.includes("INVOICE_CREATE"));
  if(invoice ? !invoiceRoutePermission(path,request.method,profile.user.role,profile.permissions) : profile.user.role!=="ADMIN"&&!seriesRead&&!brandingRead)throw new AuthError(403,"No tienes permiso para esta operación.");
  const base=new URL(process.env.BILLING_API_URL??"http://localhost:8084");
  if(!["http:","https:"].includes(base.protocol)||base.username||base.password||base.search||base.hash)throw Error("Configuración inválida");
  const url=new URL("/api/v1/"+path,base);url.search=request.nextUrl.search;
  const headers=new Headers({Authorization:"Bearer "+token,"X-Correlation-Id":crypto.randomUUID()});
  let body:BodyInit|undefined;
  if(!["GET","HEAD"].includes(request.method)){
   const type=request.headers.get("Content-Type")??"application/json";
   headers.set("Content-Type",type);
   body=new Uint8Array(await readAccountBody(request,6*1024*1024));
  }
  const response=await fetch(url,{method:request.method,headers,body,cache:"no-store",redirect:"error",signal:AbortSignal.timeout(35000)});
  if(!response.ok){const error=await response.json().catch(()=>({}));
   const oldRegister=path==="invoices/register"&&error.code==="INVALID_REQUEST"&&(!error.parameter||error.parameter==="id");
   return json({detail:oldRegister?"Facturación no reconoce la consulta actual de Comprobantes. Reinicia el servicio de Facturación (8084) con la versión actualizada y vuelve a intentar.":error.detail??"No se pudo completar la operación de Facturación",code:error.code,fieldErrors:error.fieldErrors},response.status);
  }
  const resultHeaders=new Headers(privateHeaders);resultHeaders.set("Content-Type",response.headers.get("Content-Type")??"application/json");
  const disposition=response.headers.get("Content-Disposition");if(disposition)resultHeaders.set("Content-Disposition",disposition);
  if(request.method==="GET"&&path.startsWith("invoices")&&(response.headers.get("Content-Type")??"").includes("json"))return json(await enrichDisplayNames(await response.json(),token,profile),response.status);
  return new Response(response.status===204?null:response.body,{status:response.status,headers:resultHeaders});
 }catch(error){return failure(error);}
}
export {handle as GET,handle as POST,handle as PUT,handle as PATCH,handle as DELETE};
