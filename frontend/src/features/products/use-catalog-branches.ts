"use client";
import { useEffect,useState } from "react";
import { useBranchOptions } from "@/features/branches/use-branch-options";
import type { Branch } from "@/features/branches/contracts";
type BranchOption=Pick<Branch,"id"|"name"|"city"|"branchType">;
export function useCatalogBranches(canReadAll:boolean,assignedBranchId?:string|null){
 const directory=useBranchOptions(canReadAll);
 const [assigned,setAssigned]=useState<BranchOption>();
 useEffect(()=>{if(canReadAll||!assignedBranchId)return;const controller=new AbortController();
  fetch("/api/auth/me",{signal:controller.signal,credentials:"same-origin",cache:"no-store"}).then(async response=>{if(!response.ok)throw Error();return response.json();}).then(profile=>{if(profile.user.branchId===assignedBranchId)setAssigned({id:assignedBranchId,name:profile.user.branchName||"Nombre de sucursal no disponible",city:null,branchType:profile.user.branchType??null});}).catch(()=>{if(!controller.signal.aborted)setAssigned({id:assignedBranchId,name:"Nombre de sucursal no disponible",city:null,branchType:null});});
  return()=>controller.abort();
 },[canReadAll,assignedBranchId]);
 const items:BranchOption[]=assignedBranchId?[assigned?.id===assignedBranchId?assigned:{id:assignedBranchId,name:"Cargando sucursal…",city:null,branchType:null}]:[];
 return {...directory,items:canReadAll?directory.items:items,loading:canReadAll&&directory.loading,error:canReadAll?directory.error:undefined};
}
