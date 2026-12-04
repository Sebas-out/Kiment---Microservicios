package com.kiments.cataloginventory.inventory.controller;

import com.kiments.cataloginventory.inventory.dto.InventoryDtos;
import com.kiments.cataloginventory.inventory.service.SaleStockService;
import com.kiments.cataloginventory.security.BranchSecurityService;
import com.kiments.cataloginventory.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/stock/sales")
@Validated
@Tag(name = "Inventario de Ventas", description = "Operaciones atómicas de descuento, devolución y consulta de estado de ventas")
public class SaleStockController {

    private final SaleStockService saleStockService;
    private final BranchSecurityService branchSecurityService;

    public SaleStockController(SaleStockService saleStockService, BranchSecurityService branchSecurityService) {
        this.saleStockService = saleStockService;
        this.branchSecurityService = branchSecurityService;
    }

    @PostMapping("/deduct")
    @PreAuthorize("hasAuthority('SALE_CREATE') or hasAuthority('STOCK_ADJUST') or hasRole('ADMIN')")
    @Operation(summary = "Descuento atómico de existencias por confirmación de venta con soporte de idempotencia")
    public ResponseEntity<InventoryDtos.SaleStockDeductionResponse> deductStock(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody InventoryDtos.SaleStockDeductionRequest request) {
        CurrentUser user = branchSecurityService.getCurrentUser();
        return ResponseEntity.ok(saleStockService.deductStock(request, idempotencyKey, user));
    }

    @PostMapping("/return")
    @PreAuthorize("hasAuthority('SALE_CANCEL') or hasAuthority('SALE_CREATE') or hasAuthority('STOCK_ADJUST') or hasRole('ADMIN')")
    @Operation(summary = "Devolución atómica de existencias por anulación de venta con soporte de idempotencia")
    public ResponseEntity<InventoryDtos.SaleStockReturnResponse> returnStock(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody InventoryDtos.SaleStockReturnRequest request) {
        CurrentUser user = branchSecurityService.getCurrentUser();
        return ResponseEntity.ok(saleStockService.returnStock(request, idempotencyKey, user));
    }

    @GetMapping("/operations/{saleId}")
    @PreAuthorize("hasAuthority('SALE_READ') or hasAuthority('SALE_CREATE') or hasAuthority('STOCK_READ') or hasRole('ADMIN')")
    @Operation(summary = "Consultar estado de la operación de inventario asociada a una venta")
    public ResponseEntity<InventoryDtos.SaleOperationStatusResponse> getOperationStatus(
            @PathVariable UUID saleId) {
        CurrentUser user = branchSecurityService.getCurrentUser();
        return ResponseEntity.ok(saleStockService.getOperationStatus(saleId, user));
    }
}
