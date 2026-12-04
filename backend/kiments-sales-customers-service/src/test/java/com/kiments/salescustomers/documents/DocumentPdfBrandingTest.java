package com.kiments.salescustomers.documents;

import com.kiments.salescustomers.documents.service.*;
import com.kiments.salescustomers.sales.domain.Sale;
import com.kiments.salescustomers.sales.domain.SaleItem;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.quotations.repository.QuotationRepository;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.lowagie.text.pdf.*;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.nio.file.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class DocumentPdfBrandingTest {
 @Test void printsCurrentCompanyLogoAndKeepsSaleValuesInBothFormats() throws Exception {
  var sales=mock(SaleRepository.class);var quotes=mock(QuotationRepository.class);var security=mock(BranchSecurityService.class);
  var sale=mock(Sale.class);var item=mock(SaleItem.class);var id=UUID.randomUUID();
  when(sales.findWithItemsById(id)).thenReturn(Optional.of(sale));
  when(sale.getCreatedAt()).thenReturn(Instant.parse("2026-12-03T15:00:00Z"));
  when(sale.getDocumentNumber()).thenReturn("NV01-00000001");when(sale.getBranchNameSnapshot()).thenReturn("Sucursal de prueba");
  when(sale.getSellerNameSnapshot()).thenReturn("Vendedor de prueba");when(sale.getCustomerNameSnapshot()).thenReturn("Cliente de prueba");
  when(sale.getItems()).thenReturn(List.of(item));when(sale.getPayments()).thenReturn(List.of());
  when(sale.getSubtotal()).thenReturn(new BigDecimal("70.00"));when(sale.getTotal()).thenReturn(new BigDecimal("70.00"));when(sale.getDiscountAmount()).thenReturn(BigDecimal.ZERO);
  when(item.getProductNameSnapshot()).thenReturn("Polo de prueba");when(item.getSkuSnapshot()).thenReturn("POLO-001");
  when(item.getColorNameSnapshot()).thenReturn("Azul");when(item.getSizeNameSnapshot()).thenReturn("M");
  when(item.getQuantity()).thenReturn(1);when(item.getUnitPrice()).thenReturn(new BigDecimal("70.00"));when(item.getTotal()).thenReturn(new BigDecimal("70.00"));when(item.getDiscountAmount()).thenReturn(BigDecimal.ZERO);
  var image=new java.awt.image.BufferedImage(320,100,java.awt.image.BufferedImage.TYPE_INT_RGB);
  var g=image.createGraphics();g.setColor(java.awt.Color.WHITE);g.fillRect(0,0,320,100);g.setColor(new java.awt.Color(25,45,80));g.setFont(new java.awt.Font("SansSerif",java.awt.Font.BOLD,34));g.drawString("KIMENTS DEMO",20,62);g.dispose();
  var bytes=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"png",bytes);
  var branding=new DocumentBranding("EMPRESA DE PRUEBA","20000000001",bytes.toByteArray());
  var renderer=new DocumentPdfRenderer(sales,quotes,security);var directory=Path.of("target/branding-preview");Files.createDirectories(directory);
  for(String format:List.of("A4","TICKET_80")){
   byte[] pdf=renderer.generateSalePdf(id,format,branding);Files.write(directory.resolve("sale-"+format+".pdf"),pdf);
   var reader=new PdfReader(pdf);var text=new PdfTextExtractor(reader).getTextFromPage(1);
   assertTrue(text.contains("EMPRESA DE PRUEBA"));assertTrue(text.contains("20000000001"));assertTrue(text.contains("70.00"));assertTrue(text.contains("NO FISCAL"));
   boolean embedded=false;for(int n=0;n<reader.getXrefSize();n++){var obj=reader.getPdfObject(n);if(obj instanceof PdfDictionary d&&PdfName.IMAGE.equals(d.getAsName(PdfName.SUBTYPE))&&d.getAsNumber(PdfName.WIDTH).intValue()==320)embedded=true;}
   assertTrue(embedded);reader.close();
  }
  assertDoesNotThrow(()->renderer.generateSalePdf(id,"A4",DocumentBranding.fallback()));
  verify(security,times(3)).enforceSaleAccess(any());
  var quotation=mock(com.kiments.salescustomers.quotations.domain.Quotation.class);var quoteId=UUID.randomUUID();
  when(quotes.findWithItemsById(quoteId)).thenReturn(Optional.of(quotation));when(quotation.getCreatedAt()).thenReturn(Instant.parse("2026-12-03T15:00:00Z"));
  when(quotation.getQuotationNumber()).thenReturn("COT01-00000001");when(quotation.getItems()).thenReturn(List.of());
  byte[] quotePdf=renderer.generateQuotationPdf(quoteId,branding);Files.write(directory.resolve("quotation-a4.pdf"),quotePdf);
  var quoteReader=new PdfReader(quotePdf);boolean quoteLogo=false;for(int n=0;n<quoteReader.getXrefSize();n++){var obj=quoteReader.getPdfObject(n);if(obj instanceof PdfDictionary d&&PdfName.IMAGE.equals(d.getAsName(PdfName.SUBTYPE)))quoteLogo=true;}assertTrue(quoteLogo);assertTrue(new PdfTextExtractor(quoteReader).getTextFromPage(1).contains("EMPRESA DE PRUEBA"));quoteReader.close();

 }
}
