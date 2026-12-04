package com.kiments.salescustomers.reports.controller;
import com.kiments.salescustomers.reports.service.UserReportService;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;import java.util.UUID;
@RestController @RequestMapping("/api/v1/reports/sales/users")
public class UserReportController {
 private final UserReportService service;
 public UserReportController(UserReportService service){this.service=service;}
 @GetMapping @PreAuthorize("hasAuthority('REPORT_READ')")
 public UserReportService.Result get(@RequestParam(required=false) UUID branchId,
 @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
 @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){return service.load(branchId,from,to);}
}
