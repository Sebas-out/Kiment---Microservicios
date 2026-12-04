package com.kiments.salescustomers.reports.controller;
import com.kiments.salescustomers.reports.service.CustomerReportService;import org.springframework.web.bind.annotation.*;import org.springframework.security.access.prepost.PreAuthorize;import org.springframework.format.annotation.DateTimeFormat;import java.time.LocalDate;import java.util.UUID;
@RestController @RequestMapping("/api/v1/reports/sales/customers")
public class CustomerReportController {
 private final CustomerReportService service;public CustomerReportController(CustomerReportService service){this.service=service;}
 @GetMapping @PreAuthorize("hasAuthority('REPORT_READ')")
 public CustomerReportService.Result get(@RequestParam(required=false) UUID branchId,@RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,@RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){return service.load(branchId,from,to);}
}
