package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import java.io.*;
import java.math.BigDecimal;
import java.util.*;

@Service
public class InvoiceExcelService {
    // Explicit bound: never silently truncate an export or monopolize the sales service.
    static final int MAX_INVOICES=1000;
    public byte[] export(InvoiceRegisterService.Session session) {
        var first=session.page(0,100,true);
        if(first.totalElements()>MAX_INVOICES) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,"EXPORT_TOO_LARGE",
                "El reporte supera 1000 comprobantes. Reduce el periodo o selecciona más filtros.");
        var rows=new ArrayList<>(first.content());
        for(int page=1;page<first.totalPages();page++) rows.addAll(session.page(page,100,true).content());
        return workbook(rows);
    }
    byte[] workbook(List<Map<String,Object>> invoices) {
        try(var book=new XSSFWorkbook(); var output=new ByteArrayOutputStream()) {
            CellStyle header=book.createCellStyle();header.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Font white=book.createFont();white.setColor(IndexedColors.WHITE.getIndex());white.setBold(true);header.setFont(white);
            CellStyle amount=book.createCellStyle();amount.setDataFormat(book.createDataFormat().getFormat("#,##0.00"));
            CellStyle stripe=book.createCellStyle();stripe.setFillForegroundColor(IndexedColors.LIGHT_CORNFLOWER_BLUE.getIndex());stripe.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            CellStyle stripeMoney=book.createCellStyle();stripeMoney.cloneStyleFrom(stripe);stripeMoney.setDataFormat(amount.getDataFormat());
            String[] detailHeaders={"Pedido","Fecha y hora (Lima)","Comprobante","Serie","Correlativo","Estado SUNAT","Modo","Ambiente","Cliente","Doc. cliente","Celular","Vendedor","Sucursal","Ítems","Pagos","Subtotal (S/)","Descuento (S/)","IGV (S/)","Total (S/)"};
            String[] itemHeaders={"Pedido","Comprobante","Fecha y hora (Lima)","Estado SUNAT","Modo","Cliente","Producto","SKU","Color","Talla","Cantidad","Precio unitario (S/)","Descuento (S/)","IGV (S/)","Total (S/)"};
            Sheet detail=book.createSheet("Detalle Ventas"), items=book.createSheet("Items Venta");
            createHeader(detail,detailHeaders,header);createHeader(items,itemHeaders,header);
            int dr=1, ir=1;
            Map<String,BigDecimal[]> totals=new LinkedHashMap<>();
            Map<String,BigDecimal[]> itemTotals=new LinkedHashMap<>();
            for(var inv:invoices) {
                String date=text(inv,"issueDate")+" "+text(inv,"issueTime");
                String state=text(inv,"status");boolean simulated=Boolean.TRUE.equals(inv.get("simulated"));
                String group=(simulated?"SIMULADO · ":"SUNAT · ")+label(state);
                String mode=simulated?"Simulado (sin validez fiscal)":"SUNAT";
                String seller=text(inv,"sellerName");if(seller.startsWith("Usuario "))seller="Vendedor sin nombre registrado";
                String order=inv.get("orderSequence")==null?"":"#"+inv.get("orderSequence");
                var lines=maps(inv.get("lines"));
                BigDecimal units=lines.stream().map(l->num(l,"quantity")).reduce(BigDecimal.ZERO,BigDecimal::add);
                Object[] values={order,date,text(inv,"documentType"),text(inv,"seriesCode"),inv.get("correlativeNumber"),label(state),mode,text(inv,"environment"),text(inv,"customerName"),text(inv,"customerDocNumber"),text(inv,"customerPhone"),seller,text(inv,"branchName"),units,inv.get("paymentCount"),num(inv,"taxableAmount"),num(inv,"discountAmount"),num(inv,"igvAmount"),num(inv,"totalAmount")};
                row(detail,dr++,values,15,amount,stripe,stripeMoney);
                var saleItems=maps(inv.get("saleItems"));
                for(var line:lines) {
                    BigDecimal[] sum=itemTotals.computeIfAbsent(group,k->new BigDecimal[]{BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO});
                    String[] lineKeys={"quantity","discountAmount","igvAmount","lineTotalAmount"};
                    for(int n=0;n<lineKeys.length;n++)sum[n]=sum[n].add(num(line,lineKeys[n]));
                    var saleLine=saleItems.stream().filter(l->Objects.equals(l.get("variantId"),line.get("variantId"))).findFirst().orElse(Map.of());
                    row(items,ir++,new Object[]{order,text(inv,"documentType")+" "+text(inv,"fullDocumentNumber"),date,label(state),mode,text(inv,"customerName"),text(line,"description"),text(line,"sku"),text(saleLine,"colorName"),text(saleLine,"sizeName"),num(line,"quantity"),num(line,"unitPriceInclIgv"),num(line,"discountAmount"),num(line,"igvAmount"),num(line,"lineTotalAmount")},11,amount,stripe,stripeMoney);
                }
                BigDecimal[] total=totals.computeIfAbsent(group,k->new BigDecimal[]{BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO});
                String[] keys={"taxableAmount","discountAmount","igvAmount","totalAmount"};
                for(int i=0;i<keys.length;i++) total[i]=total[i].add(num(inv,keys[i]));
            }
            finish(detail,dr-1,detailHeaders.length);finish(items,ir-1,itemHeaders.length);
            // Status-separated totals: pending, rejected, voided and simulations are never reported as accepted sales.
            dr++;
            for(var total:totals.entrySet()) {
                Row r=detail.createRow(dr++);r.createCell(0).setCellValue("TOTAL "+total.getKey());
                for(int i=0;i<4;i++){Cell c=r.createCell(15+i);c.setCellValue(total.getValue()[i].doubleValue());c.setCellStyle(amount);}
            }
            ir++;
            for(var total:itemTotals.entrySet()) {
                Row r=items.createRow(ir++);r.createCell(0).setCellValue("TOTAL "+total.getKey());
                int[] cols={10,12,13,14};
                for(int n=0;n<cols.length;n++){Cell c=r.createCell(cols[n]);c.setCellValue(total.getValue()[n].doubleValue());if(n>0)c.setCellStyle(amount);}
            }
            Row note=items.createRow(ir+1);note.createCell(0).setCellValue("Importes fiscales del comprobante. Simulados sin validez tributaria. Totales separados por estado.");
            book.write(output);return output.toByteArray();
        }catch(IOException e){throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR,"EXCEL_GENERATION_FAILED","No se pudo generar el reporte Excel.");}
    }
    private void createHeader(Sheet sheet,String[] names,CellStyle style){Row r=sheet.createRow(0);r.setHeightInPoints(28);for(int i=0;i<names.length;i++){Cell c=r.createCell(i);c.setCellValue(names[i]);c.setCellStyle(style);}}
    private void row(Sheet sheet,int index,Object[] values,int moneyStart,CellStyle amount,CellStyle stripe,CellStyle stripeMoney){Row r=sheet.createRow(index);r.setHeightInPoints(25);for(int i=0;i<values.length;i++){Cell c=r.createCell(i);Object value=values[i];if(value instanceof Number n)c.setCellValue(n.doubleValue());else c.setCellValue(safe(value==null?"":value.toString()));if(i>=moneyStart)c.setCellStyle(index%2==0?stripeMoney:amount);else if(index%2==0)c.setCellStyle(stripe);}}
    private void finish(Sheet sheet,int last,int columns){sheet.createFreezePane(0,1);sheet.setAutoFilter(new CellRangeAddress(0,Math.max(0,last),0,columns-1));sheet.setZoom(90);for(int i=0;i<columns;i++){sheet.autoSizeColumn(i);sheet.setColumnWidth(i,Math.min(48*256,Math.max(12*256,sheet.getColumnWidth(i)+500)));}sheet.setRepeatingRows(new CellRangeAddress(0,0,-1,-1));sheet.getPrintSetup().setLandscape(true);sheet.setFitToPage(true);}
    static String safe(String value){if(!value.isEmpty()&&"=+-@\t\r\n".indexOf(value.charAt(0))>=0)return "'"+value;return value;}
    private static String text(Map<String,Object> map,String key){Object value=map.get(key);return value==null?"":value.toString();}
    private static BigDecimal num(Map<String,Object> map,String key){Object value=map.get(key);return value==null?BigDecimal.ZERO:new BigDecimal(value.toString());}
    @SuppressWarnings("unchecked") private static List<Map<String,Object>> maps(Object value){return value instanceof List<?> list?(List<Map<String,Object>>)list:List.of();}
    private static String label(String state){return switch(state){case "ACCEPTED"->"Aceptado";case "ACCEPTED_WITH_OBSERVATIONS"->"Aceptado con observaciones";case "REJECTED"->"Rechazado";case "VOIDED"->"De baja";case "VOID_PENDING"->"Baja pendiente";default->"Pendiente";};}
}
