package com.kiments.cataloginventory.inventory.controller;
import com.kiments.cataloginventory.inventory.service.CriticalStockService;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.*;
@RestController @RequestMapping("/api/v1/stock/critical")
public class CriticalStockController {
 private final CriticalStockService service;
 public CriticalStockController(CriticalStockService service){this.service=service;}
 @GetMapping @PreAuthorize("hasAuthority('STOCK_READ')")
 public List<CriticalStockService.Entry> get(@RequestParam(required=false) UUID branchId){return service.load(branchId);}
}
