package com.kiments.salescustomers.documents.service;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
public class DocumentPdfService {
 private final DocumentPdfRenderer renderer;private final DocumentBrandingClient branding;
 public DocumentPdfService(DocumentPdfRenderer renderer,DocumentBrandingClient branding){this.renderer=renderer;this.branding=branding;}
 public byte[] generateSalePdf(UUID id,String format){return generateSalePdf(id,format,null);}
 public byte[] generateSalePdf(UUID id,String format,String authorization){var identity=branding.load(authorization);return renderer.generateSalePdf(id,format,identity);}
 public byte[] generateQuotationPdf(UUID id){return generateQuotationPdf(id,null);}
 public byte[] generateQuotationPdf(UUID id,String authorization){var identity=branding.load(authorization);return renderer.generateQuotationPdf(id,identity);}
}
