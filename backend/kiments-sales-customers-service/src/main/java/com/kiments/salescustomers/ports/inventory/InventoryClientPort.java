package com.kiments.salescustomers.ports.inventory;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface InventoryClientPort {

    record SaleStockItem(UUID variantId, int quantity) {}

    record SaleStockDeductionRequest(
            UUID saleId,
            UUID branchId,
            String referenceCode,
            String reason,
            List<SaleStockItem> items
    ) {}

    record SaleStockDeductionResponse(
            UUID operationId,
            UUID saleId,
            String status,
            Instant processedAt
    ) {}

    record SaleStockReturnRequest(
            UUID saleId,
            UUID branchId,
            String referenceCode,
            String reason,
            List<SaleStockItem> items
    ) {}

    record SaleStockReturnResponse(
            UUID operationId,
            UUID saleId,
            String status,
            Instant processedAt
    ) {}

    record InventoryOperationStatus(
            UUID operationId,
            UUID saleId,
            String status,
            Instant processedAt
    ) {}

    SaleStockDeductionResponse deductStock(SaleStockDeductionRequest request, String idempotencyKey, String bearerToken);

    SaleStockReturnResponse returnStock(SaleStockReturnRequest request, String idempotencyKey, String bearerToken);

    InventoryOperationStatus getOperationStatus(UUID saleId, String bearerToken);
}
