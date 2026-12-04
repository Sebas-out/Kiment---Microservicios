import {test} from "node:test";
import assert from "node:assert/strict";
import {voidResultLabel} from "../src/features/ms03/void-result.ts";
const base={invoiceId:"i",invoiceStatus:"VOIDED",operationId:"op",operationStatus:"PROCESSING",description:null,requiresAttention:false,operationCode:"RC-20261203-00001",ticket:null,responseCode:null,hasCdr:false,simulated:false};
test("A row marked voided does not invent SUNAT acceptance when the operation is pending",()=>{assert.equal(voidResultLabel(base).tone,"pending");assert.equal(voidResultLabel({...base,operationStatus:"ACCEPTED"}).tone,"accepted");});
test("Rejections and local simulations remain distinct from SUNAT acceptance",()=>{assert.equal(voidResultLabel({...base,operationStatus:"REJECTED"}).tone,"rejected");assert.equal(voidResultLabel({...base,operationStatus:"ACCEPTED",simulated:true}).tone,"simulated");assert.equal(voidResultLabel({...base,operationStatus:"NONE"}).tone,"neutral");});
