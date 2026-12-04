import {test} from "node:test";
import assert from "node:assert/strict";
import {billingRequestFormat} from "../src/features/company/request-format.ts";
test("Certificate and logo POST accept browser multipart boundaries",()=>{
 for(const path of ["sunat/certificate","company/logo"]){const format=billingRequestFormat(path,"POST");assert.equal(format.test("multipart/form-data; boundary=----browser-boundary"),true);assert.equal(format.test("application/json"),false);assert.equal(format.test("text/plain"),false);}
});
test("Other billing mutations remain JSON-only, including similar upload paths",()=>{
 for(const [path,method] of [["sunat/config","PUT"],["sunat/config/test","POST"],["sunat/certificate/other","POST"],["company/logo","PATCH"],["invoices/uuid/void","POST"]]){const format=billingRequestFormat(path,method);assert.equal(format.test("application/json; charset=utf-8"),true);assert.equal(format.test("multipart/form-data; boundary=anything"),false);}
});
