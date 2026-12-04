package com.kiments.salescustomers.documents.controller;

import com.kiments.salescustomers.documents.service.DocumentPdfService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Documentos PDF", description = "Generación y descarga de comprobantes internos y cotizaciones en PDF")
public class DocumentPdfController {

    private final DocumentPdfService pdfService;

    public DocumentPdfController(DocumentPdfService pdfService) {
        this.pdfService = pdfService;
    }

    @GetMapping("/sales/{id}/documents/pdf")
    @PreAuthorize("hasAuthority('SALE_READ') or hasAuthority('SALE_CREATE')")
    @Operation(summary = "Obtener documento PDF de venta (format: A4 o TICKET_80)")
    public ResponseEntity<byte[]> getSalePdf(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "A4") String format,
            @RequestParam(defaultValue = "false") boolean download,
            @RequestHeader(value="Authorization",required=false) String authorization) {
        byte[] pdfBytes = pdfService.generateSalePdf(id, format,authorization);
        String filename = "venta-" + id + ("TICKET_80".equalsIgnoreCase(format) ? "-ticket" : "") + ".pdf";

        ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(filename)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(pdfBytes);
    }

    @GetMapping("/quotations/{id}/documents/pdf")
    @PreAuthorize("hasAuthority('QUOTATION_READ') or hasAuthority('QUOTATION_CREATE')")
    @Operation(summary = "Obtener documento PDF de cotización")
    public ResponseEntity<byte[]> getQuotationPdf(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "false") boolean download,
            @RequestHeader(value="Authorization",required=false) String authorization) {
        byte[] pdfBytes = pdfService.generateQuotationPdf(id,authorization);
        String filename = "cotizacion-" + id + ".pdf";

        ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(filename)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(pdfBytes);
    }
}
