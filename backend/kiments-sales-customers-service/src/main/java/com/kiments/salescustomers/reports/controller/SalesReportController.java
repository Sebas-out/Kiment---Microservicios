package com.kiments.salescustomers.reports.controller;

import com.kiments.salescustomers.reports.dto.ReportDtos;
import com.kiments.salescustomers.reports.service.SalesExcelExportService;
import com.kiments.salescustomers.reports.service.SalesReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports/sales")
@Tag(name = "Reportes Comerciales de Ventas", description = "Resumen de ventas del día/mes, tendencias diarias, desglose por comprobante y exportación a Excel")
public class SalesReportController {

    private final SalesReportService reportService;
    private final SalesExcelExportService excelService;

    public SalesReportController(SalesReportService reportService, SalesExcelExportService excelService) {
        this.reportService = reportService;
        this.excelService = excelService;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('REPORT_READ')")
    @Operation(summary = "Obtener KPIs consolidados de ventas (día, mes, periodo, ticket promedio y cantidad de comprobantes)")
    public ResponseEntity<ReportDtos.SalesSummaryResponse> getSummary(
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(reportService.getSummary(branchId, from, to));
    }

    @GetMapping("/daily")
    @PreAuthorize("hasAuthority('REPORT_READ')")
    @Operation(summary = "Obtener serie temporal de ventas emitidas por día para gráficos de línea")
    public ResponseEntity<List<ReportDtos.DailyTrendPoint>> getDailyTrend(
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(reportService.getDailyTrend(branchId, from, to));
    }

    @GetMapping("/by-document-type")
    @PreAuthorize("hasAuthority('REPORT_READ')")
    @Operation(summary = "Obtener distribución de ventas por tipo de comprobante (Nota de Venta, Boleta, Factura)")
    public ResponseEntity<List<ReportDtos.DocumentTypeDistribution>> getByDocumentType(
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(reportService.getByDocumentType(branchId, from, to));
    }

    @GetMapping("/by-status")
    @PreAuthorize("hasAuthority('REPORT_READ')")
    @Operation(summary = "Obtener porcentaje y conteo de comprobantes emitidos frente a anulados")
    public ResponseEntity<List<ReportDtos.StatusDistribution>> getByStatus(
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(reportService.getByStatus(branchId, from, to));
    }

    @GetMapping("/by-branch")
    @PreAuthorize("hasAuthority('REPORT_READ')")
    @Operation(summary = "Obtener ventas consolidadas por sucursal")
    public ResponseEntity<List<ReportDtos.BranchDistribution>> getByBranch(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(reportService.getByBranch(from, to));
    }

    @GetMapping("/excel")
    @PreAuthorize("hasAnyAuthority('REPORT_READ','SALE_READ','SALE_CREATE')")
    @Operation(summary = "Exportar reporte comercial de ventas en formato Excel (.xlsx); por defecto usa Hoy en America/Lima")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required=false) String query,
            @RequestParam(required=false) String orderNumber,
            @RequestParam(required=false) Long orderSequence,
            @RequestParam(required=false) UUID customerId,
            @RequestParam(required=false) UUID sellerId,
            @RequestParam(required=false) com.kiments.salescustomers.sales.domain.SaleDocumentType documentType,
            @RequestParam(required=false) com.kiments.salescustomers.sales.domain.CommercialStatus status) {
        byte[] excelBytes = excelService.exportSalesExcel(branchId,from,to,new SalesExcelExportService.ExportFilters(query,orderNumber,orderSequence,customerId,sellerId,documentType,status));
        String filename = "reporte-ventas-" + LocalDate.now(SalesExcelExportService.LIMA_ZONE) + ".xlsx";

        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(filename)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(excelBytes);
    }
}
