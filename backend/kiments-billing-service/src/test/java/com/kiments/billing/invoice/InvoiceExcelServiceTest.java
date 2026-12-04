package com.kiments.billing.invoice;
import org.junit.jupiter.api.Test;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.CellType;
import java.io.ByteArrayInputStream;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class InvoiceExcelServiceTest {
    @Test void exportsFiscalAmountsShortOrdersAndSafeTextWithoutMixingStatuses() throws Exception {
        Map<String,Object> accepted=invoice("ACCEPTED",false,118);
        Map<String,Object> rejected=invoice("REJECTED",false,99);
        Map<String,Object> simulated=invoice("ACCEPTED",true,50);
        byte[] bytes=new InvoiceExcelService().workbook(List.of(accepted,rejected,simulated));
        try(var book=new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertEquals(List.of("Detalle Ventas","Items Venta"),List.of(book.getSheetName(0),book.getSheetName(1)));
            var detail=book.getSheetAt(0);var items=book.getSheetAt(1);
            assertEquals("#16",detail.getRow(1).getCell(0).getStringCellValue());
            assertEquals("'@cliente",detail.getRow(1).getCell(8).getStringCellValue());
            assertEquals("Bryan",detail.getRow(1).getCell(11).getStringCellValue());
            assertEquals(CellType.NUMERIC,detail.getRow(1).getCell(18).getCellType());
            assertEquals(118,detail.getRow(1).getCell(18).getNumericCellValue());
            assertTrue(detail.getPaneInformation().isFreezePane());
            assertEquals("A1:S4",detail.getCTWorksheet().getAutoFilter().getRef());
            assertEquals("Azul",items.getRow(1).getCell(8).getStringCellValue());
            assertEquals(18,items.getRow(1).getCell(13).getNumericCellValue());
            assertEquals("A1:O4",items.getCTWorksheet().getAutoFilter().getRef());
            assertEquals("TOTAL SUNAT · Aceptado",items.getRow(5).getCell(0).getStringCellValue());
            assertEquals(118,items.getRow(5).getCell(14).getNumericCellValue());
            assertEquals("TOTAL SUNAT · Aceptado",detail.getRow(5).getCell(0).getStringCellValue());
            assertEquals(118,detail.getRow(5).getCell(18).getNumericCellValue());
            assertEquals("TOTAL SUNAT · Rechazado",detail.getRow(6).getCell(0).getStringCellValue());
            assertEquals(99,detail.getRow(6).getCell(18).getNumericCellValue());
            assertEquals("TOTAL SIMULADO · Aceptado",detail.getRow(7).getCell(0).getStringCellValue());
            assertEquals(50,detail.getRow(7).getCell(18).getNumericCellValue());
        }
    }
    @Test void emptyWorkbookHasHeadersAndNoInventedFiscalTotals() throws Exception {
        try(var book=new XSSFWorkbook(new ByteArrayInputStream(new InvoiceExcelService().workbook(List.of())))) {
            assertEquals("A1:S1",book.getSheetAt(0).getCTWorksheet().getAutoFilter().getRef());
            assertEquals(1,book.getSheetAt(0).getPhysicalNumberOfRows());
        }
    }
    static Map<String,Object> invoice(String status,boolean simulated,int total) {
        var inv=new HashMap<String,Object>();
        inv.put("orderSequence",16);inv.put("issueDate","2026-12-03");inv.put("issueTime","10:00:00");
        inv.put("documentType","BOLETA");inv.put("seriesCode","B001");inv.put("correlativeNumber",1);
        inv.put("fullDocumentNumber","B001-00000001");inv.put("customerName","@cliente");
        inv.put("sellerName","Bryan");inv.put("branchName","SJL");inv.put("status",status);inv.put("simulated",simulated);
        inv.put("taxableAmount",100);inv.put("discountAmount",0);inv.put("igvAmount",18);inv.put("totalAmount",total);
        inv.put("lines",List.of(Map.of("variantId","v1","description","Polo","sku","SKU1","quantity",1,"unitPriceInclIgv",118,"discountAmount",0,"igvAmount",18,"lineTotalAmount",total)));
        inv.put("saleItems",List.of(Map.of("variantId","v1","colorName","Azul","sizeName","M")));
        return inv;
    }
}
