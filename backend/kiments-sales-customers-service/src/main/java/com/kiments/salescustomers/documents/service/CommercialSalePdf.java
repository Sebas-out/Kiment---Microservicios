package com.kiments.salescustomers.documents.service;
import com.kiments.salescustomers.sales.domain.Sale;
import com.lowagie.text.*;import com.lowagie.text.pdf.*;
import java.awt.Color;import java.io.ByteArrayOutputStream;import java.math.BigDecimal;import java.time.ZoneId;import java.time.format.DateTimeFormatter;
/** Commercial notes have no invented fiscal tax or SUNAT acceptance. Fiscal PDFs come from MS-04. */
final class CommercialSalePdf {
 private static final Color NAVY=new Color(35,52,79),BORDER=new Color(218,225,236),SOFT=new Color(239,243,249);
 private static String text(Object value){return value==null?"-":value.toString();}
 private static String money(BigDecimal value){return value==null?"-":"S/ "+value.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString();}
 private static Font font(float size,boolean bold){return FontFactory.getFont(bold?FontFactory.HELVETICA_BOLD:FontFactory.HELVETICA,size,NAVY);}
 static byte[] render(Sale sale,DocumentBranding brand,boolean ticket){
  try{var output=new ByteArrayOutputStream();float height=Math.max(540,440+sale.getItems().size()*48+sale.getPayments().size()*22);
   var document=new Document(ticket?new Rectangle(226.77f,Math.min(14400,height)):PageSize.A4,ticket?10:36,ticket?10:36,20,24);PdfWriter.getInstance(document,output);document.open();
   var small=font(ticket?7:8,false);var normal=font(ticket?8:9,false);var bold=font(ticket?8:9,true);var title=font(ticket?11:15,true);
   var identity=new PdfPCell();identity.setBorder(Rectangle.NO_BORDER);identity.setPadding(5);
   if(brand.logo()!=null)try{var logo=Image.getInstance(brand.logo());logo.scaleToFit(ticket?100:95,ticket?45:60);logo.setAlignment(Element.ALIGN_CENTER);identity.addElement(logo);}catch(Exception ignored){}
   var business=new Paragraph(brand.name(),title);business.setAlignment(ticket?Element.ALIGN_CENTER:Element.ALIGN_LEFT);identity.addElement(business);
   for(String line:new String[]{brand.ruc().isBlank()?"":"RUC: "+brand.ruc(),brand.address(),brand.phone().isBlank()?"":"Tel.: "+brand.phone(),brand.email()})if(line!=null&&!line.isBlank()){var paragraph=new Paragraph(line,small);paragraph.setAlignment(ticket?Element.ALIGN_CENTER:Element.ALIGN_LEFT);identity.addElement(paragraph);}
   var header=new PdfPTable(ticket?new float[]{1}:new float[]{3,2});header.setWidthPercentage(100);header.addCell(identity);
   var box=new PdfPCell();box.setBorderColor(BORDER);box.setPadding(10);box.setBackgroundColor(SOFT);var name=new Paragraph("NOTA DE VENTA",title);name.setAlignment(Element.ALIGN_CENTER);box.addElement(name);var number=new Paragraph(text(sale.getDocumentNumber()!=null?sale.getDocumentNumber():sale.getOrderNumber()),bold);number.setAlignment(Element.ALIGN_CENTER);box.addElement(number);var notice=new Paragraph("DOCUMENTO NO FISCAL",small);notice.setAlignment(Element.ALIGN_CENTER);box.addElement(notice);header.addCell(box);header.setSpacingAfter(12);document.add(header);
   var meta=new PdfPTable(new float[]{ticket?1.2f:1,3});meta.setWidthPercentage(100);meta.setSpacingAfter(12);
   row(meta,"Fecha y hora:",DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(ZoneId.of("America/Lima")).format(sale.getCreatedAt()),bold,normal);
   row(meta,"Cliente:",text(sale.getCustomerNameSnapshot()),bold,normal);row(meta,"Documento:",text(sale.getCustomerDocNumSnapshot()),bold,normal);
   if(!ticket)row(meta,"Dirección:",text(sale.getCustomerAddressSnapshot()),bold,normal);
   row(meta,"Sucursal:",text(sale.getBranchNameSnapshot()),bold,normal);row(meta,"Vendedor:",text(sale.getSellerNameSnapshot()),bold,normal);document.add(meta);
   var items=new PdfPTable(ticket?new float[]{.9f,3.3f,1.3f}:new float[]{.65f,.7f,1.4f,3.5f,1.1f,1.2f});items.setWidthPercentage(100);items.setSpacingAfter(12);
   String[] labels=ticket?new String[]{"CANT.","DETALLE","TOTAL"}:new String[]{"CANT.","UND.","CÓDIGO","DESCRIPCIÓN","P. UNIT.","TOTAL"};
   for(String label:labels){var cell=new PdfPCell(new Phrase(label,FontFactory.getFont(FontFactory.HELVETICA_BOLD,ticket?7:8,Color.WHITE)));cell.setBackgroundColor(NAVY);cell.setBorderColor(BORDER);cell.setPadding(ticket?3:5);items.addCell(cell);}items.setHeaderRows(1);
   for(var item:sale.getItems()){
    add(items,Integer.toString(item.getQuantity()),normal,Element.ALIGN_CENTER);
    if(!ticket){add(items,"NIU",small,Element.ALIGN_CENTER);add(items,text(item.getSkuSnapshot()),small,Element.ALIGN_LEFT);}
    String description=text(item.getProductNameSnapshot())+"\n"+text(item.getColorNameSnapshot())+" / "+text(item.getSizeNameSnapshot());if(ticket)description+="\nSKU: "+text(item.getSkuSnapshot())+" | P.U.: "+money(item.getUnitPrice());add(items,description,normal,Element.ALIGN_LEFT);
    if(!ticket)add(items,money(item.getUnitPrice()),normal,Element.ALIGN_RIGHT);add(items,money(item.getTotal()),bold,Element.ALIGN_RIGHT);
   }document.add(items);
   var totals=new PdfPTable(new float[]{2,1.5f});totals.setWidthPercentage(ticket?100:45);totals.setHorizontalAlignment(Element.ALIGN_RIGHT);row(totals,"Subtotal",money(sale.getSubtotal()),normal,bold);row(totals,"Descuento",money(sale.getDiscountAmount()),normal,bold);row(totals,"TOTAL",money(sale.getTotal()),title,title);totals.setSpacingAfter(14);document.add(totals);
   if(!sale.getPayments().isEmpty()){var label=new Paragraph("FORMA DE PAGO",bold);label.setSpacingAfter(5);document.add(label);for(var payment:sale.getPayments()){String line=text(payment.getPaymentMethodNameSnapshot())+": "+money(payment.getAmountApplied());if(payment.getOperationCode()!=null)line+=" | Op.: "+payment.getOperationCode();document.add(new Paragraph(line,small));}}
   if(sale.getObservations()!=null&&!sale.getObservations().isBlank()){var notes=new Paragraph("Observaciones: "+sale.getObservations(),small);notes.setSpacingBefore(10);document.add(notes);}
   var footer=new Paragraph("Documento comercial interno. No es un comprobante electrónico.\nGracias por su compra.",small);footer.setSpacingBefore(15);footer.setAlignment(Element.ALIGN_CENTER);document.add(footer);document.close();return output.toByteArray();
  }catch(Exception error){throw new IllegalStateException("No se pudo generar el documento comercial",error);}
 }
 private static void row(PdfPTable table,String key,String value,Font keyFont,Font valueFont){add(table,key,keyFont,Element.ALIGN_LEFT);add(table,value,valueFont,Element.ALIGN_LEFT);}
 private static void add(PdfPTable table,String value,Font font,int alignment){var cell=new PdfPCell(new Phrase(value,font));cell.setPadding(4);cell.setBorderColor(BORDER);cell.setHorizontalAlignment(alignment);table.addCell(cell);}
}
