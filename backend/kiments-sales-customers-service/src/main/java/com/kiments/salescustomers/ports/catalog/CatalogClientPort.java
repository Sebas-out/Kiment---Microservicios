package com.kiments.salescustomers.ports.catalog;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

public interface CatalogClientPort {

    record VariantSnapshot(
            UUID id,
            UUID productId,
            String productName,
            String colorName,
            String colorHex,
            String sizeName,
            String sku,
            String barcode,
            BigDecimal price,
            BigDecimal wholesalePrice,
            boolean enabled,
            int totalStock,
            Map<UUID, Integer> stockByBranch
    ) {}

    VariantSnapshot getVariant(UUID variantId, UUID branchId, String bearerToken);
}
