package com.kiments.cataloginventory.inventory.service;

import com.kiments.cataloginventory.catalog.domain.ProductVariant;
import com.kiments.cataloginventory.catalog.repository.ProductVariantRepository;
import com.kiments.cataloginventory.config.WebCorrelationFilter;
import com.kiments.cataloginventory.exception.ApiException;
import com.kiments.cataloginventory.inventory.domain.StockBalance;
import com.kiments.cataloginventory.inventory.domain.StockMovement;
import com.kiments.cataloginventory.inventory.domain.StockOperation;
import com.kiments.cataloginventory.inventory.domain.StockOperationType;
import com.kiments.cataloginventory.inventory.dto.InventoryDtos;
import com.kiments.cataloginventory.inventory.repository.StockBalanceRepository;
import com.kiments.cataloginventory.inventory.repository.StockMovementRepository;
import com.kiments.cataloginventory.inventory.repository.StockOperationRepository;
import com.kiments.cataloginventory.security.BranchSecurityService;
import com.kiments.cataloginventory.security.CurrentUser;
import com.kiments.cataloginventory.shared.idempotency.IdempotencyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class SaleStockServiceImpl implements SaleStockService {

    private static final Logger log = LoggerFactory.getLogger(SaleStockServiceImpl.class);

    private static final String DEDUCT_ENDPOINT = "/api/v1/stock/sales/deduct";
    private static final String RETURN_ENDPOINT = "/api/v1/stock/sales/return";

    private final StockBalanceRepository balanceRepository;
    private final StockOperationRepository operationRepository;
    private final StockMovementRepository movementRepository;
    private final ProductVariantRepository variantRepository;
    private final BranchSecurityService branchSecurityService;
    private final IdempotencyService idempotencyService;

    public SaleStockServiceImpl(
            StockBalanceRepository balanceRepository,
            StockOperationRepository operationRepository,
            StockMovementRepository movementRepository,
            ProductVariantRepository variantRepository,
            BranchSecurityService branchSecurityService,
            IdempotencyService idempotencyService) {
        this.balanceRepository = balanceRepository;
        this.operationRepository = operationRepository;
        this.movementRepository = movementRepository;
        this.variantRepository = variantRepository;
        this.branchSecurityService = branchSecurityService;
        this.idempotencyService = idempotencyService;
    }

    @Override
    @Transactional
    public InventoryDtos.SaleStockDeductionResponse deductStock(
            InventoryDtos.SaleStockDeductionRequest request,
            String idempotencyKey,
            CurrentUser user) {

        log.info("Iniciando descuento de stock para venta {} en sucursal {}", request.saleId(), request.branchId());

        // 1. Idempotencia persistente en PostgreSQL
        String currentHash = idempotencyService.hashPayload(request);
        Optional<InventoryDtos.SaleStockDeductionResponse> cached = idempotencyService.findExistingResponse(
                idempotencyKey, DEDUCT_ENDPOINT, currentHash, InventoryDtos.SaleStockDeductionResponse.class);
        if (cached.isPresent()) {
            log.info("Retornando respuesta de descuento idempotente previa para key {}", idempotencyKey);
            return cached.get();
        }

        // 2. Control de alcance por sucursal
        branchSecurityService.enforceBranchAccess(request.branchId());

        // 3. Prevenir doble descuento de la misma venta bajo otra clave
        Optional<StockOperation> existingSaleOut = operationRepository.findByReferenceTypeAndReferenceIdAndType(
                "SALE", request.saleId().toString(), StockOperationType.SALE_OUT);
        if (existingSaleOut.isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "SALE_ALREADY_DEDUCTED",
                    "La venta " + request.saleId() + " ya tiene un descuento de stock registrado previamente.");
        }

        // 4. Validar y consolidar líneas
        if (request.items() == null || request.items().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_SALE_ITEMS",
                    "La solicitud de descuento debe contener al menos una línea");
        }

        Map<UUID, Integer> consolidated = new LinkedHashMap<>();
        for (InventoryDtos.SaleStockItem item : request.items()) {
            if (item.variantId() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_VARIANT_ID", "El id de variante es obligatorio");
            }
            if (item.quantity() <= 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_QUANTITY",
                        "La cantidad debe ser mayor a 0 para todas las líneas de venta");
            }
            consolidated.merge(item.variantId(), item.quantity(), Integer::sum);
        }

        // 5. Bloqueo pesimista en orden determinístico (evita deadlocks bajo ventas concurrentes)
        List<UUID> sortedVariantIds = consolidated.keySet().stream().sorted().toList();
        List<StockBalance> balances = balanceRepository.findByBranchIdAndVariantIdInForUpdate(
                request.branchId(), sortedVariantIds);
        Map<UUID, StockBalance> balanceMap = balances.stream()
                .collect(Collectors.toMap(b -> b.getVariant().getId(), b -> b));

        // 6. Validaciones atómicas de existencia y existencias suficientes
        for (UUID variantId : sortedVariantIds) {
            ProductVariant variant;
            if (balanceMap.containsKey(variantId)) {
                variant = balanceMap.get(variantId).getVariant();
            } else {
                variant = variantRepository.findById(variantId).orElseThrow(() ->
                        new ApiException(HttpStatus.NOT_FOUND, "VARIANT_NOT_FOUND",
                                "Variante no encontrada con id: " + variantId));
            }

            if (!variant.isEnabled() || !variant.getProduct().isEnabled()) {
                throw new ApiException(HttpStatus.CONFLICT, "VARIANT_DISABLED",
                        "La variante '" + variant.getSku() + "' (" + variant.getProduct().getName() + ") o su producto están deshabilitados");
            }

            int currentStock = balanceMap.containsKey(variantId) ? balanceMap.get(variantId).getQuantity() : 0;
            int requiredStock = consolidated.get(variantId);

            if (currentStock < requiredStock) {
                throw new ApiException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK",
                        "Stock insuficiente en la sucursal para la variante '" + variant.getSku() +
                                "' (" + variant.getProduct().getName() + "). Requerido: " + requiredStock + ", Disponible: " + currentStock);
            }
        }

        // 7. Registrar operación de inventario (SALE_OUT)
        String correlationId = org.slf4j.MDC.get(WebCorrelationFilter.MDC_KEY);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }
        String reason = (request.reason() != null && !request.reason().isBlank())
                ? request.reason().trim()
                : "Venta " + (request.referenceCode() != null ? request.referenceCode() : request.saleId());

        StockOperation operation = new StockOperation(
                UUID.randomUUID(),
                StockOperationType.SALE_OUT,
                user.userId(),
                "SALE",
                "SALE",
                request.saleId().toString(),
                reason,
                correlationId
        );
        operationRepository.save(operation);

        // 8. Descontar existencias y persistir movimientos
        for (UUID variantId : sortedVariantIds) {
            int qtyToDeduct = consolidated.get(variantId);
            StockBalance balance = balanceMap.get(variantId);
            int beforeQuantity = balance.getQuantity();
            balance.adjustQuantity(-qtyToDeduct);
            int afterQuantity = balance.getQuantity();

            ProductVariant variant = balance.getVariant();
            String variantDetail = variant.getColor().getName() + " / " + variant.getSize().getName() + " — " + variant.getSku();

            StockMovement movement = new StockMovement(
                    UUID.randomUUID(),
                    operation,
                    variant,
                    request.branchId(),
                    beforeQuantity,
                    -qtyToDeduct,
                    afterQuantity,
                    variant.getProduct().getName(),
                    variantDetail,
                    "Usuario " + user.userId(),
                    "Sucursal " + request.branchId(),
                    null
            );
            movementRepository.save(movement);
        }

        // 9. Construir respuesta exitosa
        InventoryDtos.SaleStockDeductionResponse response = new InventoryDtos.SaleStockDeductionResponse(
                operation.getId(),
                request.saleId(),
                "DEDUCTED",
                operation.getOccurredAt()
        );

        // 10. Persistir registro de idempotencia en la misma transacción
        idempotencyService.recordInCurrentTransaction(
                idempotencyKey,
                user.userId(),
                DEDUCT_ENDPOINT,
                currentHash,
                HttpStatus.OK.value(),
                response
        );

        log.info("Descuento de stock completado exitosamente para venta {}. Operación: {}", request.saleId(), operation.getId());
        return response;
    }

    @Override
    @Transactional
    public InventoryDtos.SaleStockReturnResponse returnStock(
            InventoryDtos.SaleStockReturnRequest request,
            String idempotencyKey,
            CurrentUser user) {

        log.info("Iniciando devolución de stock para venta anulada {} en sucursal {}", request.saleId(), request.branchId());

        // 1. Idempotencia persistente en PostgreSQL
        String currentHash = idempotencyService.hashPayload(request);
        Optional<InventoryDtos.SaleStockReturnResponse> cached = idempotencyService.findExistingResponse(
                idempotencyKey, RETURN_ENDPOINT, currentHash, InventoryDtos.SaleStockReturnResponse.class);
        if (cached.isPresent()) {
            log.info("Retornando respuesta de devolución idempotente previa para key {}", idempotencyKey);
            return cached.get();
        }

        // 2. Control de alcance por sucursal
        branchSecurityService.enforceBranchAccess(request.branchId());

        // 3. Prevenir doble devolución de la misma venta
        Optional<StockOperation> existingReturn = operationRepository.findByReferenceTypeAndReferenceIdAndType(
                "SALE", request.saleId().toString(), StockOperationType.SALE_RETURN);
        if (existingReturn.isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "SALE_ALREADY_RETURNED",
                    "La venta " + request.saleId() + " ya tiene una devolución de inventario registrada.");
        }

        // 4. Verificar que exista un descuento previo realmente aplicado
        StockOperation deductOp = operationRepository.findByReferenceTypeAndReferenceIdAndType(
                "SALE", request.saleId().toString(), StockOperationType.SALE_OUT).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "SALE_DEDUCTION_NOT_FOUND",
                        "No se encontró un descuento previo de inventario para la venta " + request.saleId()));

        List<StockMovement> deductMovements = movementRepository.findByOperationId(deductOp.getId());
        if (deductMovements.isEmpty()) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "INCONSISTENT_SALE_DATA",
                    "La operación de descuento original no contiene movimientos de stock asociados");
        }

        // 5. Validar que la sucursal coincida con la sucursal de la venta original
        UUID originalBranchId = deductMovements.get(0).getBranchId();
        if (!originalBranchId.equals(request.branchId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RETURN_BRANCH",
                    "La sucursal de devolución (" + request.branchId() + ") no coincide con la sucursal de la venta original (" + originalBranchId + ")");
        }

        // 6. Validar y consolidar líneas de devolución
        if (request.items() == null || request.items().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_RETURN_ITEMS",
                    "La solicitud de devolución debe contener al menos una línea");
        }

        Map<UUID, Integer> returnMap = new LinkedHashMap<>();
        for (InventoryDtos.SaleStockItem item : request.items()) {
            if (item.variantId() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_VARIANT_ID", "El id de variante es obligatorio");
            }
            if (item.quantity() <= 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_QUANTITY",
                        "La cantidad a devolver debe ser mayor a 0 para todas las líneas");
            }
            returnMap.merge(item.variantId(), item.quantity(), Integer::sum);
        }

        // 7. No permitir devolver más de lo descontado originalmente
        Map<UUID, Integer> originalDeducted = deductMovements.stream()
                .collect(Collectors.toMap(
                        m -> m.getVariant().getId(),
                        m -> Math.abs(m.getDelta()),
                        Integer::sum
                ));

        for (Map.Entry<UUID, Integer> entry : returnMap.entrySet()) {
            UUID variantId = entry.getKey();
            int returnQty = entry.getValue();
            Integer originalQty = originalDeducted.get(variantId);

            if (originalQty == null || returnQty > originalQty) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RETURN_QUANTITY",
                        "La cantidad a devolver (" + returnQty + ") para la variante " + variantId +
                                " excede la cantidad descontada en la venta original (" + (originalQty != null ? originalQty : 0) + ")");
            }
        }

        // 8. Bloqueo pesimista ordenado sobre los saldos
        List<UUID> sortedVariantIds = returnMap.keySet().stream().sorted().toList();
        List<StockBalance> balances = balanceRepository.findByBranchIdAndVariantIdInForUpdate(
                request.branchId(), sortedVariantIds);
        Map<UUID, StockBalance> balanceMap = balances.stream()
                .collect(Collectors.toMap(b -> b.getVariant().getId(), b -> b));

        // 9. Registrar operación de devolución (SALE_RETURN)
        String correlationId = org.slf4j.MDC.get(WebCorrelationFilter.MDC_KEY);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }
        String reason = (request.reason() != null && !request.reason().isBlank())
                ? request.reason().trim()
                : "Devolución venta " + (request.referenceCode() != null ? request.referenceCode() : request.saleId());

        StockOperation returnOperation = new StockOperation(
                UUID.randomUUID(),
                StockOperationType.SALE_RETURN,
                user.userId(),
                "SALE",
                "SALE",
                request.saleId().toString(),
                reason,
                correlationId
        );
        operationRepository.save(returnOperation);

        // 10. Restaurar saldos y persistir movimientos
        for (UUID variantId : sortedVariantIds) {
            int qtyToReturn = returnMap.get(variantId);
            StockBalance balance = balanceMap.get(variantId);

            if (balance == null) {
                ProductVariant variant = variantRepository.findById(variantId).orElseThrow(() ->
                        new ApiException(HttpStatus.NOT_FOUND, "VARIANT_NOT_FOUND", "Variante no encontrada: " + variantId));
                balance = new StockBalance(UUID.randomUUID(), variant, request.branchId(), 0);
                balance = balanceRepository.save(balance);
            }

            int beforeQuantity = balance.getQuantity();
            balance.adjustQuantity(qtyToReturn);
            int afterQuantity = balance.getQuantity();

            ProductVariant variant = balance.getVariant();
            String variantDetail = variant.getColor().getName() + " / " + variant.getSize().getName() + " — " + variant.getSku();

            StockMovement movement = new StockMovement(
                    UUID.randomUUID(),
                    returnOperation,
                    variant,
                    request.branchId(),
                    beforeQuantity,
                    qtyToReturn,
                    afterQuantity,
                    variant.getProduct().getName(),
                    variantDetail,
                    "Usuario " + user.userId(),
                    "Sucursal " + request.branchId(),
                    null
            );
            movementRepository.save(movement);
        }

        // 11. Construir respuesta exitosa
        InventoryDtos.SaleStockReturnResponse response = new InventoryDtos.SaleStockReturnResponse(
                returnOperation.getId(),
                request.saleId(),
                "RETURNED",
                returnOperation.getOccurredAt()
        );

        // 12. Persistir registro de idempotencia en la misma transacción
        idempotencyService.recordInCurrentTransaction(
                idempotencyKey,
                user.userId(),
                RETURN_ENDPOINT,
                currentHash,
                HttpStatus.OK.value(),
                response
        );

        log.info("Devolución de stock completada exitosamente para venta {}. Operación: {}", request.saleId(), returnOperation.getId());
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryDtos.SaleOperationStatusResponse getOperationStatus(UUID saleId, CurrentUser user) {
        if (saleId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SALE_ID", "El id de venta es obligatorio");
        }

        // Primero verificar si fue devuelta
        Optional<StockOperation> returnOp = operationRepository.findByReferenceTypeAndReferenceIdAndType(
                "SALE", saleId.toString(), StockOperationType.SALE_RETURN);
        if (returnOp.isPresent()) {
            return new InventoryDtos.SaleOperationStatusResponse(
                    returnOp.get().getId(),
                    saleId,
                    "RETURNED",
                    returnOp.get().getOccurredAt()
            );
        }

        // Luego verificar si fue descontada
        Optional<StockOperation> deductOp = operationRepository.findByReferenceTypeAndReferenceIdAndType(
                "SALE", saleId.toString(), StockOperationType.SALE_OUT);
        if (deductOp.isPresent()) {
            return new InventoryDtos.SaleOperationStatusResponse(
                    deductOp.get().getId(),
                    saleId,
                    "DEDUCTED",
                    deductOp.get().getOccurredAt()
            );
        }

        throw new ApiException(HttpStatus.NOT_FOUND, "SALE_OPERATION_NOT_FOUND",
                "No se encontró ninguna operación de inventario para la venta " + saleId);
    }
}
