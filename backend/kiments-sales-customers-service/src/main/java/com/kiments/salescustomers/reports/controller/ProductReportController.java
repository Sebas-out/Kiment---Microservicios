package com.kiments.salescustomers.reports.controller;
import com.kiments.salescustomers.reports.service.ProductReportService;
import org.springframework.web.bind.annotation.*;import org.springframework.security.access.prepost.PreAuthorize;import org.springframework.format.annotation.DateTimeFormat;import java.time.LocalDate;import java.util.UUID;
@RestController @RequestMapping("/api/v1/reports/sales/products")
public class ProductReportController {
 private final ProductReportService service;public ProductReportController(ProductReportService service){this.service=service;}
 @GetMapping @PreAuthorize("hasAuthority('REPORT_READ')")
 public ProductReportService.Result get(@RequestParam(required=false) UUID branchId,@RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,@RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){return service.load(branchId,from,to);}
}
