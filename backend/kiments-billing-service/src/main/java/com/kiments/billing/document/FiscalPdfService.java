package com.kiments.billing.document;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.company.Company;
import com.kiments.billing.crypto.StorageService;
import com.kiments.billing.invoice.Invoice;
import com.kiments.billing.invoice.InvoiceLine;
import com.kiments.billing.invoice.InvoiceType;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatEnvironment;
import com.kiments.billing.sunat.xml.QrCodeService;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;

/**
 * Generador de representación impresa PDF (A4 y Ticket térmico 80mm) con OpenPDF y QR SUNAT.
 */
@Service
public class FiscalPdfService {

    private static final Color BRAND_DARK = new Color(23, 37, 64);
    private static final Color BORDER_LIGHT = new Color(210, 220, 234);
    private static final Color HEADER_BG = new Color(237, 242, 249);
    private static final Color WARN_RED = new Color(180, 35, 24);

    private final QrCodeService qrCodeService;
    private final StorageService storageService;

    public FiscalPdfService(QrCodeService qrCodeService, StorageService storageService) {
        this.qrCodeService = qrCodeService;
        this.storageService = storageService;
    }

    public byte[] renderA4(Invoice inv) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 30, 30, 28, 30);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14, BRAND_DARK);
            Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.DARK_GRAY);
            Font normalFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.DARK_GRAY);
            Font smallFont = FontFactory.getFont(FontFactory.HELVETICA, 8, Color.GRAY);
            Font warnFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8, WARN_RED);

            // Banner de ambiente no productivo / simulado
            String banner = nonProductionBanner(inv);
            if (banner != null) {
                Paragraph pWarn = new Paragraph(banner, warnFont);
                pWarn.setAlignment(Element.ALIGN_CENTER);
                pWarn.setSpacingAfter(8f);
                doc.add(pWarn);
            }

            // Cabecera Emisor + Recuadro RUC/Serie
            PdfPTable header = new PdfPTable(new float[]{1.2f, 2.5f, 2.0f});
            header.setWidthPercentage(100);

            PdfPCell logoCell = new PdfPCell();
            logoCell.setBorder(Rectangle.NO_BORDER);
            logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            addLogoIfPresent(logoCell, inv.getCompany(), 95, 65);
            header.addCell(logoCell);

            PdfPCell issuerCell = new PdfPCell();
            issuerCell.setBorder(Rectangle.NO_BORDER);
            issuerCell.addElement(new Paragraph(inv.getIssuerBusinessName(), titleFont));
            if (inv.getIssuerTradeName()!=null&&!inv.getIssuerTradeName().equalsIgnoreCase(inv.getIssuerBusinessName())) {
                issuerCell.addElement(new Paragraph(inv.getIssuerTradeName(), boldFont));
            }
            issuerCell.addElement(new Paragraph(inv.getIssuerAddress(), smallFont));
            issuerCell.addElement(new Paragraph("Ubigeo: " + inv.getIssuerUbigeo()
                    + " | Est. SUNAT: " + inv.getIssuerEstablishmentCode(), smallFont));
            if(inv.getCompany()!=null){if(inv.getCompany().getPhone()!=null)issuerCell.addElement(new Paragraph("Tel.: "+inv.getCompany().getPhone(),smallFont));if(inv.getCompany().getEmail()!=null)issuerCell.addElement(new Paragraph(inv.getCompany().getEmail(),smallFont));}
            header.addCell(issuerCell);

            PdfPCell docBox = new PdfPCell();
            docBox.setBorderColor(BRAND_DARK);
            docBox.setBorderWidth(1.5f);
            docBox.setPadding(8f);
            Paragraph pRuc = new Paragraph("R.U.C. " + inv.getIssuerRuc(), boldFont);
            pRuc.setAlignment(Element.ALIGN_CENTER);
            String typeLabel = inv.getDocumentType() == InvoiceType.FACTURA
                    ? "FACTURA ELECTRÓNICA" : "BOLETA DE VENTA ELECTRÓNICA";
            Paragraph pType = new Paragraph(typeLabel, titleFont);
            pType.setAlignment(Element.ALIGN_CENTER);
            Paragraph pNum = new Paragraph(inv.getFullDocumentNumber(), titleFont);
            pNum.setAlignment(Element.ALIGN_CENTER);
            docBox.addElement(pRuc);
            docBox.addElement(pType);
            docBox.addElement(pNum);
            header.addCell(docBox);
            header.setSpacingAfter(12f);
            doc.add(header);

            // Datos del cliente y fecha
            PdfPTable clientTable = new PdfPTable(new float[]{1.2f, 3.8f});
            clientTable.setWidthPercentage(100);
            addKvRow(clientTable, "Fecha / Hora:", inv.getIssueDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " "
                    + inv.getIssueTime().format(DateTimeFormatter.ofPattern("HH:mm:ss")), boldFont, normalFont);
            addKvRow(clientTable, "Cliente:", inv.getCustomerName(), boldFont, normalFont);
            addKvRow(clientTable, inv.getCustomerDocType().name() + ":",
                    inv.getCustomerDocNumber() != null ? inv.getCustomerDocNumber() : "—", boldFont, normalFont);
            addKvRow(clientTable, "Dirección:",
                    inv.getCustomerAddress() != null ? inv.getCustomerAddress() : "—", boldFont, normalFont);
            addKvRow(clientTable, "Moneda / Cond.:",
                    inv.getCurrencyCode() + " · " + inv.getPaymentCondition().name(), boldFont, normalFont);
            addKvRow(clientTable, "Estado fiscal:", statusLabel(inv), boldFont, normalFont);
            clientTable.setSpacingAfter(10f);
            doc.add(clientTable);

            // Tabla de ítems
            PdfPTable items = new PdfPTable(new float[]{0.8f, 0.9f, 1.4f, 3.6f, 1.1f, 1.2f});
            items.setWidthPercentage(100);
            String[] cols = {"CANT.", "UND", "SKU", "DESCRIPCIÓN", "P. UNIT", "TOTAL"};
            for (String col : cols) {
                PdfPCell c = new PdfPCell(new Phrase(col, FontFactory.getFont(FontFactory.HELVETICA_BOLD,9,Color.WHITE)));
                c.setBackgroundColor(BRAND_DARK);
                c.setBorderColor(BORDER_LIGHT);
                c.setPadding(5f);
                items.addCell(c);
            }
            items.setHeaderRows(1);
            for (InvoiceLine line : inv.getLines()) {
                addCell(items, line.getQuantity().setScale(2, RoundingMode.HALF_UP).toPlainString(), normalFont, Element.ALIGN_RIGHT);
                addCell(items, line.getUnitCode(), normalFont, Element.ALIGN_CENTER);
                addCell(items, line.getSku(), smallFont, Element.ALIGN_LEFT);
                addCell(items, line.getDescription(), normalFont, Element.ALIGN_LEFT);
                addCell(items, line.getUnitPriceInclIgv().setScale(2, RoundingMode.HALF_UP).toPlainString(), normalFont, Element.ALIGN_RIGHT);
                addCell(items, line.getLineTotalAmount().toPlainString(), normalFont, Element.ALIGN_RIGHT);
            }
            items.setSpacingAfter(10f);
            doc.add(items);

            // Totales y QR
            PdfPTable bottom = new PdfPTable(new float[]{2.5f, 2.5f});
            bottom.setWidthPercentage(100);

            PdfPCell qrCell = new PdfPCell();
            qrCell.setBorder(Rectangle.NO_BORDER);
            if (inv.getQrPayload() != null) {
                byte[] qrPng = qrCodeService.renderQrPng(inv.getQrPayload(), 140);
                Image qrImg = Image.getInstance(qrPng);
                qrImg.scaleToFit(95, 95);
                qrCell.addElement(qrImg);
            }
            qrCell.addElement(new Paragraph(inv.getAmountInWords(), boldFont));
            if (inv.getXmlDigestValue() != null) {
                qrCell.addElement(new Paragraph("Resumen XML: " + inv.getXmlDigestValue(), smallFont));
            }
            bottom.addCell(qrCell);

            PdfPTable totals = new PdfPTable(new float[]{1.5f, 1.2f});
            totals.setWidthPercentage(100);
            addKvRow(totals, "OP. GRAVADA (PEN):", inv.getTaxableAmount().toPlainString(), boldFont, normalFont);
            addKvRow(totals, "IGV (" + inv.getIgvRate().toPlainString() + "%):", inv.getIgvAmount().toPlainString(), boldFont, normalFont);
            addKvRow(totals, "IMPORTE TOTAL:", "S/ " + inv.getTotalAmount().toPlainString(), titleFont, titleFont);
            PdfPCell totalsWrapper = new PdfPCell(totals);
            totalsWrapper.setBorder(Rectangle.NO_BORDER);
            bottom.addCell(totalsWrapper);
            doc.add(bottom);
            Paragraph representation=new Paragraph("Representación impresa del comprobante electrónico. Estado SUNAT: "+statusLabel(inv)+".",smallFont);representation.setSpacingBefore(12);doc.add(representation);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "PDF_GENERATION_FAILED",
                    "Error al generar representación impresa A4: " + ex.getMessage());
        }
    }

    public byte[] renderTicket80mm(Invoice inv) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            float widthPt = 226.77f; // 80mm
            float heightPt = 620f + inv.getLines().size() * 28f;
            Document doc = new Document(new Rectangle(widthPt, heightPt), 10, 10, 12, 12);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.BLACK);
            Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8, Color.BLACK);
            Font normalFont = FontFactory.getFont(FontFactory.HELVETICA, 8, Color.BLACK);
            Font smallFont = FontFactory.getFont(FontFactory.HELVETICA, 7, Color.DARK_GRAY);
            Font warnFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7, WARN_RED);

            String banner = nonProductionBanner(inv);
            if (banner != null) {
                Paragraph w = new Paragraph(banner, warnFont);
                w.setAlignment(Element.ALIGN_CENTER);
                w.setSpacingAfter(4f);
                doc.add(w);
            }

            Image companyLogo=logoImage(inv.getCompany(),120,55);
            if(companyLogo!=null){companyLogo.setAlignment(Element.ALIGN_CENTER);companyLogo.setSpacingAfter(6);doc.add(companyLogo);}
            Paragraph biz = new Paragraph(inv.getIssuerBusinessName(), titleFont);
            biz.setAlignment(Element.ALIGN_CENTER);
            doc.add(biz);
            Paragraph rucP = new Paragraph("RUC: " + inv.getIssuerRuc() + "\n" + inv.getIssuerAddress(), smallFont);
            rucP.setAlignment(Element.ALIGN_CENTER);
            rucP.setSpacingAfter(6f);
            doc.add(rucP);
            if(inv.getCompany()!=null){String contact=(inv.getCompany().getPhone()==null?"":"Tel.: "+inv.getCompany().getPhone())+(inv.getCompany().getEmail()==null?"":"\n"+inv.getCompany().getEmail());if(!contact.isBlank()){Paragraph info=new Paragraph(contact,smallFont);info.setAlignment(Element.ALIGN_CENTER);info.setSpacingAfter(5);doc.add(info);}}


            String typeLabel = inv.getDocumentType() == InvoiceType.FACTURA
                    ? "FACTURA ELECTRÓNICA" : "BOLETA DE VENTA ELECTRÓNICA";
            Paragraph docTitle = new Paragraph(typeLabel + "\n" + inv.getFullDocumentNumber(), boldFont);
            docTitle.setAlignment(Element.ALIGN_CENTER);
            docTitle.setSpacingAfter(6f);
            doc.add(docTitle);

            doc.add(new Paragraph("Fecha: " + inv.getIssueDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " "
                    + inv.getIssueTime().format(DateTimeFormatter.ofPattern("HH:mm:ss")), smallFont));
            doc.add(new Paragraph("Cliente: " + inv.getCustomerName(), smallFont));
            doc.add(new Paragraph("Doc.: " + inv.getCustomerDocType() + " "
                    + (inv.getCustomerDocNumber() != null ? inv.getCustomerDocNumber() : "—"), smallFont));
            doc.add(new Paragraph("----------------------------------------", smallFont));

            PdfPTable detail=new PdfPTable(new float[]{.9f,3.2f,1.3f});detail.setWidthPercentage(100);detail.setSpacingBefore(6);detail.setSpacingAfter(8);
            for(String label:new String[]{"CANT.","DETALLE","TOTAL"}){PdfPCell cell=new PdfPCell(new Phrase(label,FontFactory.getFont(FontFactory.HELVETICA_BOLD,7,Color.WHITE)));cell.setBackgroundColor(BRAND_DARK);cell.setPadding(3);detail.addCell(cell);}detail.setHeaderRows(1);
            for(InvoiceLine line:inv.getLines()){
                addCell(detail,line.getQuantity().setScale(2,RoundingMode.HALF_UP).toPlainString(),smallFont,Element.ALIGN_CENTER);
                addCell(detail,line.getDescription()+"\nCOD: "+line.getSku()+" | UND: "+line.getUnitCode()+"\nP.U.: S/ "+line.getUnitPriceInclIgv().setScale(2,RoundingMode.HALF_UP).toPlainString(),smallFont,Element.ALIGN_LEFT);
                addCell(detail,"S/ "+line.getLineTotalAmount().toPlainString(),boldFont,Element.ALIGN_RIGHT);
            }
            doc.add(detail);
            doc.add(new Paragraph("----------------------------------------", smallFont));
            doc.add(new Paragraph("OP. GRAVADA: S/ " + inv.getTaxableAmount().toPlainString(), normalFont));
            doc.add(new Paragraph("IGV (" + inv.getIgvRate().toPlainString() + "%): S/ " + inv.getIgvAmount().toPlainString(), normalFont));
            doc.add(new Paragraph("TOTAL: S/ " + inv.getTotalAmount().toPlainString(), titleFont));
            doc.add(new Paragraph(inv.getAmountInWords(), smallFont));

            if (inv.getQrPayload() != null) {
                byte[] qrPng = qrCodeService.renderQrPng(inv.getQrPayload(), 120);
                Image qrImg = Image.getInstance(qrPng);
                qrImg.setAlignment(Element.ALIGN_CENTER);
                qrImg.scaleToFit(85, 85);
                doc.add(qrImg);
            }

            Paragraph footer = new Paragraph("Estado: " + statusLabel(inv)
                    + (inv.getXmlDigestValue() != null ? "\nHash: " + inv.getXmlDigestValue() : ""), smallFont);
            footer.setAlignment(Element.ALIGN_CENTER);
            doc.add(footer);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "TICKET_GENERATION_FAILED",
                    "Error al generar ticket PDF 80mm: " + ex.getMessage());
        }
    }

    private String statusLabel(Invoice invoice){return switch(invoice.getStatus()){case ACCEPTED->"Aceptado";case ACCEPTED_WITH_OBSERVATIONS->"Aceptado con observaciones";case REJECTED->"Rechazado";case VOIDED->"De baja";case VOID_PENDING->"Baja pendiente";case UNKNOWN->"Pendiente de confirmación";default->"Pendiente de envío o respuesta";};}

    private String nonProductionBanner(Invoice inv) {
        if (inv.getIntegrationMode() == IntegrationMode.SIMULADO) {
            return "MODO SIMULADO LOCAL — SIN VALIDEZ TRIBUTARIA NI ACEPTACIÓN SUNAT";
        }
        if (inv.getEnvironment() == SunatEnvironment.BETA) {
            return "AMBIENTE DE PRUEBAS BETA SUNAT — SIN VALIDEZ TRIBUTARIA";
        }
        return null;
    }

    private Image logoImage(Company company,float maxW,float maxH){
        if(company==null||company.getLogoStorageKey()==null)return null;
        try{Image image=Image.getInstance(storageService.read(company.getLogoStorageKey()));image.scaleToFit(maxW,maxH);return image;}
        catch(Exception ignored){return null;}
    }
    private void addLogoIfPresent(PdfPCell cell,Company company,float maxW,float maxH){Image image=logoImage(company,maxW,maxH);if(image!=null)cell.addElement(image);}

    private void addKvRow(PdfPTable table, String key, String value, Font keyFont, Font valFont) {
        PdfPCell k = new PdfPCell(new Phrase(key, keyFont));
        k.setBorder(Rectangle.NO_BORDER);
        k.setPadding(2f);
        PdfPCell v = new PdfPCell(new Phrase(value, valFont));
        v.setBorder(Rectangle.NO_BORDER);
        v.setPadding(2f);
        table.addCell(k);
        table.addCell(v);
    }

    private void addCell(PdfPTable table, String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBorderColor(BORDER_LIGHT);
        cell.setHorizontalAlignment(align);
        cell.setPadding(4f);
        table.addCell(cell);
    }
}
