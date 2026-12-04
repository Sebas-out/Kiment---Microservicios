package com.kiments.cataloginventory.inventory.service;

import com.kiments.cataloginventory.inventory.dto.InventoryDtos;
import com.kiments.cataloginventory.security.CurrentUser;

import java.util.UUID;

public interface SaleStockService {

    InventoryDtos.SaleStockDeductionResponse deductStock(
            InventoryDtos.SaleStockDeductionRequest request,
            String idempotencyKey,
            CurrentUser user);

    InventoryDtos.SaleStockReturnResponse returnStock(
            InventoryDtos.SaleStockReturnRequest request,
            String idempotencyKey,
            CurrentUser user);

    InventoryDtos.SaleOperationStatusResponse getOperationStatus(
            UUID saleId,
            CurrentUser user);
}
