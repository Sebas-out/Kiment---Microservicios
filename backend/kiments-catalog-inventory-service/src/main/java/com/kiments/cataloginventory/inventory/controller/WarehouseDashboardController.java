package com.kiments.cataloginventory.inventory.controller;
import com.kiments.cataloginventory.inventory.service.WarehouseDashboardService;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/stock/dashboard")
@PreAuthorize("hasAuthority('STOCK_READ') and hasAuthority('PRODUCT_READ')")
public class WarehouseDashboardController {
 private final WarehouseDashboardService service;
 public WarehouseDashboardController(WarehouseDashboardService service){this.service=service;}
 @GetMapping public WarehouseDashboardService.Result get(@RequestParam(required=false) UUID branchId){return service.load(branchId);}
}
