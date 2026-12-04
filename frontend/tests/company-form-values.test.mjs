import {test} from "node:test";
import assert from "node:assert/strict";
import {formValues} from "../src/features/company/form-values.ts";
test("Nullable API fields retain controlled input defaults across loading and editing",()=>{
 const defaults={solUser:"",clientId:"",billUrl:"",igv:18,enabled:false};
 const loaded=formValues(defaults,{solUser:null,clientId:null,billUrl:undefined,igv:null,enabled:true});
 assert.deepEqual(loaded,{solUser:"",clientId:"",billUrl:"",igv:18,enabled:true});
 assert.deepEqual(formValues(defaults,{...loaded,solUser:"MODDATOS",igv:0}),{solUser:"MODDATOS",clientId:"",billUrl:"",igv:0,enabled:true});
 assert.equal(defaults.enabled,false);
});
test("Only public form fields are projected; server metadata and secret fields are excluded",()=>{
 const projected=formValues({solUser:"",clientId:""},{solUser:"MODDATOS",version:4,solPassword:"do-not-copy",certificateBytes:"private"});
 assert.deepEqual(projected,{solUser:"MODDATOS",clientId:""});
});
