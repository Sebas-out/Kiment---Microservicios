package com.kiments.salescustomers.sales.service;

import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.ports.catalog.CatalogClientPort;
import com.kiments.salescustomers.sales.domain.DiscountType;
import com.kiments.salescustomers.sales.domain.PriceType;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.shared.MoneyUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
public class SaleCalculationService {

    private final CatalogClientPort catalogClient;

    public SaleCalculationService(CatalogClientPort catalogClient) {
        this.catalogClient = catalogClient;
    }

    public record CalculatedLine(
            CatalogClientPort.VariantSnapshot variant,
            int quantity,
            PriceType priceType,
            BigDecimal unitPrice,
            BigDecimal lineSubtotal,
            BigDecimal lineDiscount,
            BigDecimal lineTotal
    ) {}

    public record CalculationResult(
            BigDecimal subtotal,
            DiscountType discountType,
            BigDecimal discountValue,
            BigDecimal discountAmount,
            BigDecimal total,
            List<CalculatedLine> lines
    ) {}

    public CalculationResult calculateSale(
            List<SaleDtos.CreateSaleItem> items,
            DiscountType discountType,
            BigDecimal discountValue,
            UUID branchId,
            String bearerToken
    ) {
        if (items == null || items.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_SALE_ITEMS", "La venta debe contener al menos un producto");
        }

        // 1. Detectar y rechazar variantes duplicadas explícitamente
        Set<UUID> seenVariants = new HashSet<>();
        for (SaleDtos.CreateSaleItem item : items) {
            if (!seenVariants.add(item.variantId())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "DUPLICATE_VARIANT_IN_ITEMS",
                        "Variante duplicada en la lista de items (ID: " + item.variantId() +
                        "). Por favor consolide las cantidades en una sola línea.");
            }
        }

        // 2. Consultar y verificar catálogo para cada variante
        List<CatalogClientPort.VariantSnapshot> variantSnapshots = new ArrayList<>(items.size());
        List<BigDecimal> lineSubtotals = new ArrayList<>(items.size());
        BigDecimal runningSubtotal = BigDecimal.ZERO;

        record IntermediateLine(CatalogClientPort.VariantSnapshot variant, int quantity, PriceType priceType, BigDecimal unitPrice, BigDecimal lineSubtotal) {}
        List<IntermediateLine> intermediateLines = new ArrayList<>(items.size());

        for (SaleDtos.CreateSaleItem item : items) {
            CatalogClientPort.VariantSnapshot snapshot = catalogClient.getVariant(item.variantId(), branchId, bearerToken);
            if (!snapshot.enabled()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VARIANT_DISABLED",
                        "La variante '" + snapshot.productName() + " (" + snapshot.sku() + ")' se encuentra desactivada en el catálogo");
            }

            BigDecimal unitPrice;
            if (item.priceType() == PriceType.WHOLESALE) {
                unitPrice = snapshot.wholesalePrice() != null ? snapshot.wholesalePrice() : snapshot.price();
            } else {
                unitPrice = snapshot.price();
            }
            unitPrice = MoneyUtils.scale(unitPrice);

            BigDecimal lineSubtotal = unitPrice.multiply(BigDecimal.valueOf(item.quantity())).setScale(MoneyUtils.SCALE, RoundingMode.HALF_UP);
            runningSubtotal = runningSubtotal.add(lineSubtotal);

            variantSnapshots.add(snapshot);
            lineSubtotals.add(lineSubtotal);
            intermediateLines.add(new IntermediateLine(snapshot, item.quantity(), item.priceType(), unitPrice, lineSubtotal));
        }

        BigDecimal scaledSubtotal = MoneyUtils.scale(runningSubtotal);

        // 3. Cálculo del descuento global
        DiscountType resolvedDiscountType = discountType != null ? discountType : DiscountType.NONE;
        BigDecimal resolvedDiscountValue = discountValue != null ? MoneyUtils.scale(discountValue) : BigDecimal.ZERO;
        BigDecimal calculatedDiscountAmount = BigDecimal.ZERO;

        if (resolvedDiscountType == DiscountType.PERCENT) {
            if (resolvedDiscountValue.compareTo(BigDecimal.valueOf(100)) > 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_PERCENT", "El porcentaje de descuento no puede ser mayor a 100%");
            }
            calculatedDiscountAmount = scaledSubtotal.multiply(resolvedDiscountValue)
                    .divide(BigDecimal.valueOf(100), MoneyUtils.SCALE, RoundingMode.HALF_UP);
        } else if (resolvedDiscountType == DiscountType.FIXED) {
            if (resolvedDiscountValue.compareTo(scaledSubtotal) > 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_AMOUNT",
                        "El monto de descuento fijo (" + resolvedDiscountValue + ") no puede ser superior al subtotal (" + scaledSubtotal + ")");
            }
            calculatedDiscountAmount = resolvedDiscountValue;
        }

        calculatedDiscountAmount = MoneyUtils.scale(calculatedDiscountAmount);
        BigDecimal total = scaledSubtotal.subtract(calculatedDiscountAmount);

        // 4. Distribuir descuento conservando céntimos exactos
        List<BigDecimal> distributedDiscounts = MoneyUtils.distributeDiscount(calculatedDiscountAmount, lineSubtotals);

        List<CalculatedLine> finalLines = new ArrayList<>(intermediateLines.size());
        for (int i = 0; i < intermediateLines.size(); i++) {
            IntermediateLine il = intermediateLines.get(i);
            BigDecimal lineDisc = distributedDiscounts.get(i);
            BigDecimal lineTot = il.lineSubtotal.subtract(lineDisc);
            finalLines.add(new CalculatedLine(
                    il.variant,
                    il.quantity,
                    il.priceType,
                    il.unitPrice,
                    il.lineSubtotal,
                    lineDisc,
                    lineTot
            ));
        }

        return new CalculationResult(
                scaledSubtotal,
                resolvedDiscountType,
                resolvedDiscountValue,
                calculatedDiscountAmount,
                total,
                finalLines
        );
    }
}
