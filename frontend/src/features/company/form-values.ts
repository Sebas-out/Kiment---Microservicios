/** API nulls must never switch a controlled form field to uncontrolled. Only known form keys are projected. */
export function formValues<T extends object>(defaults:T,input:Partial<{[K in keyof T]:T[K]|null}>):T {
 const result={...defaults};
 for(const key of Object.keys(defaults) as (keyof T)[]){const value=input[key];if(value!==null&&value!==undefined)result[key]=value as T[keyof T];}
 return result;
}
