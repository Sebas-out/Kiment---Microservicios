/** Upload routes accept multipart; all other billing mutations remain JSON-only. */
export function billingRequestFormat(path:string,method:string):RegExp {
 return method==="POST"&&(path==="sunat/certificate"||path==="company/logo")
  ? /^multipart\/form-data\s*;/i
  : /^application\/json(?:\s*;|$)/i;
}
