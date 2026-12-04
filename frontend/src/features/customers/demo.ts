import "server-only";
import type {CustomerRecord} from "./store";
export function demoCustomers():CustomerRecord[]{
 if(process.env.NODE_ENV!=="development"||process.env.KIMENTS_LOCAL_DEMO!=="1")return [];
 return ["Ana García López","María Torres Díaz","Lucía Fernández","Textiles Demo S.A.C.","Carla Mendoza","Valeria Ramos","CLIENTE DEMO 01","Sofía Castro","Daniela Pérez","Andrea Flores","Rosa Salazar","Paula Rojas"].map((name,i)=>({id:"demo-client-"+i,name,documentType:i===3?"RUC":i===6?"SIN_DOCUMENTO":"DNI",document:i===3?"20000000001":i===6?"":String(10000000+i),phone:"900000"+String(i).padStart(3,"0"),email:"cliente"+i+"@example.invalid",address:"Dirección ficticia para demostración",enabled:true,createdAt:"2026-11-27T15:00:00Z",updatedAt:"2026-11-27T15:00:00Z",createdBy:"Administrador DEMO"}));
}
