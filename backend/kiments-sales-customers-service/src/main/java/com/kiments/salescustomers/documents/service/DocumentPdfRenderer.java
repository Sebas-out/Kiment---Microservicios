package com.kiments.salescustomers.documents.service;

import com.kiments.salescustomers.quotations.domain.Quotation;
import com.kiments.salescustomers.quotations.domain.QuotationItem;
import com.kiments.salescustomers.quotations.repository.QuotationRepository;
import com.kiments.salescustomers.sales.domain.Sale;
import com.kiments.salescustomers.sales.domain.SaleItem;
import com.kiments.salescustomers.sales.domain.SalePayment;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Service
public class DocumentPdfRenderer {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("America/Lima"));

    private final SaleRepository saleRepository;
    private final QuotationRepository quotationRepository;
    private final BranchSecurityService securityService;

    public DocumentPdfRenderer(SaleRepository saleRepository,
                              QuotationRepository quotationRepository,
                              BranchSecurityService securityService) {
        this.saleRepository = saleRepository;
        this.quotationRepository = quotationRepository;
        this.securityService = securityService;
    }

    @Transactional(readOnly = true)
    public byte[] generateSalePdf(UUID saleId, String format,DocumentBranding branding) {
        Sale sale = saleRepository.findWithItemsById(saleId)
                .orElseThrow(() -> new IllegalArgumentException("Venta no encontrada: " + saleId));
        securityService.enforceSaleAccess(sale);

        boolean isTicket = "TICKET_80".equalsIgnoreCase(format) || "TICKET".equalsIgnoreCase(format);
        return isTicket ? buildSaleTicketPdf(sale,branding) : buildSaleA4Pdf(sale,branding);
    }

    @Transactional(readOnly = true)
    public byte[] generateQuotationPdf(UUID quotationId,DocumentBranding branding) {
        Quotation quotation = quotationRepository.findWithItemsById(quotationId)
                .orElseThrow(() -> new IllegalArgumentException("Cotización no encontrada: " + quotationId));
        securityService.enforceBranchAccess(quotation.getBranchId());

        return buildQuotationA4Pdf(quotation,branding);
    }

    private byte[] buildSaleTicketPdf(Sale sale,DocumentBranding branding){return CommercialSalePdf.render(sale,branding,true);}
    private byte[] buildSaleA4Pdf(Sale sale,DocumentBranding branding){return CommercialSalePdf.render(sale,branding,false);}

    private byte[] buildQuotationA4Pdf(Quotation quotation,DocumentBranding branding) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 36, 36, 36, 36);

        try {
            PdfWriter.getInstance(document, out);
            document.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
            Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
            Font normalFont = FontFactory.getFont(FontFactory.HELVETICA, 9);

            addLogo(document,branding,140,60);
            Paragraph header = new Paragraph(branding.name()+" — COTIZACIÓN COMERCIAL", titleFont);
            header.setAlignment(Element.ALIGN_CENTER);
            header.setSpacingAfter(15);
            document.add(header);
            addCompanyRuc(document,branding,normalFont);

            PdfPTable metaTable = new PdfPTable(2);
            metaTable.setWidthPercentage(100);
            metaTable.setSpacingAfter(15);

            metaTable.addCell(dataCell("Nº Cotización: " + quotation.getQuotationNumber() + "\n" +
                    "Sucursal: " + quotation.getBranchNameSnapshot() + "\n" +
                    "Fecha: " + DATE_FORMATTER.format(quotation.getCreatedAt()) + "\n" +
                    "Vendedor: " + quotation.getSellerNameSnapshot(), normalFont, Element.ALIGN_LEFT));

            metaTable.addCell(dataCell("Cliente: " + quotation.getCustomerNameSnapshot() + "\n" +
                    quotation.getCustomerDocTypeSnapshot() + ": " + (quotation.getCustomerDocNumSnapshot() != null ? quotation.getCustomerDocNumSnapshot() : "-") + "\n" +
                    "Teléfono: " + (quotation.getCustomerPhoneSnapshot() != null ? quotation.getCustomerPhoneSnapshot() : "-") + "\n" +
                    "Email: " + (quotation.getCustomerEmailSnapshot() != null ? quotation.getCustomerEmailSnapshot() : "-"), normalFont, Element.ALIGN_LEFT));

            document.add(metaTable);

            PdfPTable table = new PdfPTable(new float[]{1f, 5f, 2f, 1.5f, 2f, 2f});
            table.setWidthPercentage(100);
            table.setSpacingAfter(15);

            table.addCell(headerCell("#", boldFont));
            table.addCell(headerCell("Descripción", boldFont));
            table.addCell(headerCell("SKU", boldFont));
            table.addCell(headerCell("Cant.", boldFont));
            table.addCell(headerCell("P. Unit", boldFont));
            table.addCell(headerCell("Importe", boldFont));

            for (QuotationItem item : quotation.getItems()) {
                table.addCell(dataCell(String.valueOf(item.getLineNumber()), normalFont, Element.ALIGN_CENTER));
                table.addCell(dataCell(item.getProductNameSnapshot() + " [" + item.getColorNameSnapshot() + " / " + item.getSizeNameSnapshot() + "]", normalFont, Element.ALIGN_LEFT));
                table.addCell(dataCell(item.getSkuSnapshot(), normalFont, Element.ALIGN_LEFT));
                table.addCell(dataCell(String.valueOf(item.getQuantity()), normalFont, Element.ALIGN_CENTER));
                table.addCell(dataCell("S/ " + item.getUnitPrice(), normalFont, Element.ALIGN_RIGHT));
                table.addCell(dataCell("S/ " + item.getSubtotal(), normalFont, Element.ALIGN_RIGHT));
            }
            document.add(table);

            Paragraph totals = new Paragraph(
                    "Subtotal: S/ " + quotation.getSubtotal() + "\n" +
                    "Descuento: S/ " + quotation.getDiscountAmount() + "\n" +
                    "TOTAL COTIZADO: S/ " + quotation.getTotal() + "\n",
                    boldFont
            );
            totals.setAlignment(Element.ALIGN_RIGHT);
            document.add(totals);

            if (quotation.getObservations() != null && !quotation.getObservations().isBlank()) {
                Paragraph obs = new Paragraph("Observaciones: " + quotation.getObservations(), normalFont);
                obs.setSpacingBefore(10);
                document.add(obs);
            }

            document.close();
            return out.toByteArray();
        } catch (DocumentException e) {
            throw new RuntimeException("Error al generar PDF de cotización", e);
        }
    }

    private PdfPCell headerCell(String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setPadding(4);
        return cell;
    }

    private PdfPCell dataCell(String text, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setHorizontalAlignment(alignment);
        cell.setPadding(4);
        return cell;
    }
    private void addLogo(Document document,DocumentBranding branding,float maxWidth,float maxHeight){
        if(branding.logo()==null)return;
        try{Image image=Image.getInstance(branding.logo());image.scaleToFit(maxWidth,maxHeight);image.setAlignment(Element.ALIGN_CENTER);image.setSpacingAfter(7);document.add(image);}catch(Exception ignored){/* Optional logo must not prevent printing a sale. */}
    }
    private void addCompanyRuc(Document document,DocumentBranding branding,Font font)throws DocumentException{
        if(branding.ruc()==null||branding.ruc().isBlank())return;
        Paragraph ruc=new Paragraph("RUC: "+branding.ruc(),font);ruc.setAlignment(Element.ALIGN_CENTER);ruc.setSpacingAfter(8);document.add(ruc);
    }

}
