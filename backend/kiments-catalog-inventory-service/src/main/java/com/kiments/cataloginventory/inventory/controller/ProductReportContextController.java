package com.kiments.cataloginventory.inventory.controller;
import com.kiments.cataloginventory.inventory.service.ProductReportContextService;
import org.springframework.web.bind.annotation.*;import org.springframework.security.access.prepost.PreAuthorize;
import jakarta.validation.Valid;import jakarta.validation.constraints.*;import java.util.*;
@RestController @RequestMapping("/api/v1/reports/inventory/products") @PreAuthorize("hasAuthority('REPORT_READ') or hasAuthority('STOCK_REPORT_READ')")
public class ProductReportContextController {
 public record Request(@NotNull @Size(max=500) List<@NotNull UUID> productIds,@NotNull @Size(max=500) List<@NotBlank @Size(max=60) String> colors){}
 private final ProductReportContextService service;public ProductReportContextController(ProductReportContextService service){this.service=service;}
 @GetMapping public ProductReportContextService.Summary summary(@RequestParam(required=false) UUID branchId){return service.summary(branchId);}
 @PostMapping("/context") public ProductReportContextService.Context context(@Valid @RequestBody Request request){return service.context(request.productIds(),request.colors());}
}
