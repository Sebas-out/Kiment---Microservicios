export type VoidResult={invoiceId:string;invoiceStatus:string;operationId:string|null;operationStatus:string;description:string|null;requiresAttention:boolean;operationCode:string|null;ticket:string|null;responseCode:string|null;hasCdr:boolean;simulated:boolean};
export function voidResultLabel(result:VoidResult):{label:string;tone:string}{
 if(result.operationStatus==="NONE")return {label:"Sin solicitud de baja",tone:"neutral"};
 if(result.simulated)return {label:"Baja simulada",tone:"simulated"};
 if(result.operationStatus==="ACCEPTED")return {label:"Baja aceptada por SUNAT",tone:"accepted"};
 if(result.operationStatus==="REJECTED")return {label:"Baja rechazada por SUNAT",tone:"rejected"};
 if(result.requiresAttention)return {label:"Requiere revisión",tone:"rejected"};
 return {label:"Baja pendiente de respuesta",tone:"pending"};
}
