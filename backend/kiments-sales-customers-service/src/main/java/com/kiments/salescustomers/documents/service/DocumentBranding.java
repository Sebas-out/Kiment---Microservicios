package com.kiments.salescustomers.documents.service;
public record DocumentBranding(String name,String ruc,byte[] logo,String address,String phone,String email){
 public DocumentBranding(String name,String ruc,byte[] logo){this(name,ruc,logo,"","","");}
 public static DocumentBranding fallback(){return new DocumentBranding("KIMENTS POS","",null);}
}
