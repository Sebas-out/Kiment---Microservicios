package com.kiments.cataloginventory.inventory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiments.cataloginventory.catalog.domain.Category;
import com.kiments.cataloginventory.catalog.domain.Color;
import com.kiments.cataloginventory.catalog.domain.Product;
import com.kiments.cataloginventory.catalog.domain.ProductVariant;
import com.kiments.cataloginventory.catalog.domain.Size;
import com.kiments.cataloginventory.catalog.repository.ProductVariantRepository;
import com.kiments.cataloginventory.exception.ApiException;
import com.kiments.cataloginventory.inventory.domain.StockBalance;
import com.kiments.cataloginventory.inventory.domain.StockMovement;
import com.kiments.cataloginventory.inventory.domain.StockOperation;
import com.kiments.cataloginventory.inventory.domain.StockOperationType;
import com.kiments.cataloginventory.inventory.dto.InventoryDtos;
import com.kiments.cataloginventory.inventory.repository.StockBalanceRepository;
import com.kiments.cataloginventory.inventory.repository.StockMovementRepository;
import com.kiments.cataloginventory.inventory.repository.StockOperationRepository;
import com.kiments.cataloginventory.inventory.service.SaleStockServiceImpl;
import com.kiments.cataloginventory.security.BranchSecurityService;
import com.kiments.cataloginventory.security.CurrentUser;
import com.kiments.cataloginventory.shared.idempotency.IdempotencyRepository;
import com.kiments.cataloginventory.shared.idempotency.IdempotencyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SaleStockBusinessRulesTests {

    private StockBalanceRepository balanceRepository;
    private StockOperationRepository operationRepository;
    private StockMovementRepository movementRepository;
    private ProductVariantRepository variantRepository;
    private BranchSecurityService branchSecurityService;
    private IdempotencyRepository idempotencyRepository;
    private IdempotencyService idempotencyService;

    private SaleStockServiceImpl saleStockService;

    private CurrentUser testUser;
    private UUID branchId;
    private UUID saleId;
    private Product testProduct;
    private ProductVariant variant1;
    private ProductVariant variant2;
    private StockBalance balance1;
    private StockBalance balance2;

    @BeforeEach
    void setUp() {
        balanceRepository = mock(StockBalanceRepository.class);
        operationRepository = mock(StockOperationRepository.class);
        movementRepository = mock(StockMovementRepository.class);
        variantRepository = mock(ProductVariantRepository.class);
        branchSecurityService = mock(BranchSecurityService.class);
        idempotencyRepository = mock(IdempotencyRepository.class);
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        idempotencyService = new IdempotencyService(idempotencyRepository, mapper);

        saleStockService = new SaleStockServiceImpl(
                balanceRepository,
                operationRepository,
                movementRepository,
                variantRepository,
                branchSecurityService,
                idempotencyService
        );

        testUser = new CurrentUser(UUID.randomUUID(), "VENDEDOR", Set.of("SALE_CREATE", "STOCK_READ"), branchId, UUID.randomUUID());
        branchId = UUID.randomUUID();
        saleId = UUID.randomUUID();

        Category category = new Category(UUID.randomUUID(), "Ropa", "Cat ropa", true);
        Color color = new Color(UUID.randomUUID(), "Azul", "#0000FF", true);
        Size sizeM = new Size(UUID.randomUUID(), "M", 1, true);
        Size sizeL = new Size(UUID.randomUUID(), "L", 2, true);

        testProduct = new Product(UUID.randomUUID(), category, "Camiseta Polo", "Desc", true, true, true);

        variant1 = new ProductVariant(UUID.randomUUID(), testProduct, color, sizeM, "POLO-AZUL-M", "775000000001", new BigDecimal("49.90"), null, true);
        variant2 = new ProductVariant(UUID.randomUUID(), testProduct, color, sizeL, "POLO-AZUL-L", "775000000002", new BigDecimal("49.90"), null, true);

        balance1 = new StockBalance(UUID.randomUUID(), variant1, branchId, 10);
        balance2 = new StockBalance(UUID.randomUUID(), variant2, branchId, 5);
    }

    @Test
    @DisplayName("Descuento atómico exitoso actualiza saldos, crea operación SALE_OUT y movimientos negativos")
    void deductStock_success() {
        UUID id1 = variant1.getId();
        UUID id2 = variant2.getId();
        List<UUID> sorted = List.of(id1, id2).stream().sorted().toList();

        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_OUT))
                .thenReturn(Optional.empty());
        when(balanceRepository.findByBranchIdAndVariantIdInForUpdate(branchId, sorted))
                .thenReturn(List.of(balance1, balance2));
        when(operationRepository.save(any(StockOperation.class))).thenAnswer(inv -> inv.getArgument(0));

        InventoryDtos.SaleStockDeductionRequest request = new InventoryDtos.SaleStockDeductionRequest(
                saleId, branchId, "BOL-0001", "Venta mostrador",
                List.of(
                        new InventoryDtos.SaleStockItem(id1, 2),
                        new InventoryDtos.SaleStockItem(id2, 1)
                )
        );

        InventoryDtos.SaleStockDeductionResponse response = saleStockService.deductStock(request, "KEY-123", testUser);

        assertThat(response).isNotNull();
        assertThat(response.saleId()).isEqualTo(saleId);
        assertThat(response.status()).isEqualTo("DEDUCTED");
        assertThat(response.operationId()).isNotNull();

        // Verificar que los saldos se descontaron correctamente
        assertThat(balance1.getQuantity()).isEqualTo(8);
        assertThat(balance2.getQuantity()).isEqualTo(4);

        // Verificar que se guardaron la operación y 2 movimientos
        verify(operationRepository, times(1)).save(any(StockOperation.class));
        verify(movementRepository, times(2)).save(any(StockMovement.class));
        verify(idempotencyRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("Descuento con stock insuficiente rechaza con 409 CONFLICT INSUFFICIENT_STOCK sin modificar saldos")
    void deductStock_insufficientStock_throwsConflict() {
        UUID id1 = variant1.getId();
        List<UUID> sorted = List.of(id1);

        balance1 = new StockBalance(UUID.randomUUID(), variant1, branchId, 2); // solo 2 disponibles

        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_OUT))
                .thenReturn(Optional.empty());
        when(balanceRepository.findByBranchIdAndVariantIdInForUpdate(branchId, sorted))
                .thenReturn(List.of(balance1));

        InventoryDtos.SaleStockDeductionRequest request = new InventoryDtos.SaleStockDeductionRequest(
                saleId, branchId, "BOL-0002", "Venta",
                List.of(new InventoryDtos.SaleStockItem(id1, 5)) // solicita 5
        );

        assertThatThrownBy(() -> saleStockService.deductStock(request, "KEY-456", testUser))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("INSUFFICIENT_STOCK");
                });

        assertThat(balance1.getQuantity()).isEqualTo(2); // no modificado
        verify(operationRepository, never()).save(any());
        verify(movementRepository, never()).save(any());
    }

    @Test
    @DisplayName("Descuento con variante deshabilitada rechaza con 409 CONFLICT VARIANT_DISABLED")
    void deductStock_variantDisabled_throwsConflict() {
        variant1.setEnabled(false);
        UUID id1 = variant1.getId();

        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_OUT))
                .thenReturn(Optional.empty());
        when(balanceRepository.findByBranchIdAndVariantIdInForUpdate(branchId, List.of(id1)))
                .thenReturn(List.of(balance1));

        InventoryDtos.SaleStockDeductionRequest request = new InventoryDtos.SaleStockDeductionRequest(
                saleId, branchId, "BOL-0003", "Venta",
                List.of(new InventoryDtos.SaleStockItem(id1, 1))
        );

        assertThatThrownBy(() -> saleStockService.deductStock(request, "KEY-789", testUser))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("VARIANT_DISABLED");
                });

        verify(operationRepository, never()).save(any());
    }

    @Test
    @DisplayName("Descuento consolida líneas repetidas de la misma variante antes de validar stock")
    void deductStock_consolidatesDuplicateLines() {
        UUID id1 = variant1.getId();
        balance1 = new StockBalance(UUID.randomUUID(), variant1, branchId, 6);

        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_OUT))
                .thenReturn(Optional.empty());
        when(balanceRepository.findByBranchIdAndVariantIdInForUpdate(branchId, List.of(id1)))
                .thenReturn(List.of(balance1));
        when(operationRepository.save(any(StockOperation.class))).thenAnswer(inv -> inv.getArgument(0));

        // 2 líneas para el mismo id1: 3 + 2 = 5
        InventoryDtos.SaleStockDeductionRequest request = new InventoryDtos.SaleStockDeductionRequest(
                saleId, branchId, "BOL-0004", "Venta",
                List.of(
                        new InventoryDtos.SaleStockItem(id1, 3),
                        new InventoryDtos.SaleStockItem(id1, 2)
                )
        );

        InventoryDtos.SaleStockDeductionResponse response = saleStockService.deductStock(request, "KEY-DUP", testUser);

        assertThat(response.status()).isEqualTo("DEDUCTED");
        assertThat(balance1.getQuantity()).isEqualTo(1); // 6 - 5 = 1
        verify(movementRepository, times(1)).save(any(StockMovement.class));
    }

    @Test
    @DisplayName("Descuento sobre venta ya descontada bajo otra clave rechaza con 409 CONFLICT SALE_ALREADY_DEDUCTED")
    void deductStock_alreadyDeducted_throwsConflict() {
        StockOperation existing = new StockOperation(UUID.randomUUID(), StockOperationType.SALE_OUT,
                testUser.userId(), "SALE", "SALE", saleId.toString(), "Venta previa", "corr-1");

        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_OUT))
                .thenReturn(Optional.of(existing));

        InventoryDtos.SaleStockDeductionRequest request = new InventoryDtos.SaleStockDeductionRequest(
                saleId, branchId, "BOL-0005", "Venta",
                List.of(new InventoryDtos.SaleStockItem(variant1.getId(), 1))
        );

        assertThatThrownBy(() -> saleStockService.deductStock(request, "NEW-KEY", testUser))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("SALE_ALREADY_DEDUCTED");
                });
    }

    @Test
    @DisplayName("Devolución exitosa restaura saldos, crea operación SALE_RETURN y movimientos positivos")
    void returnStock_success() {
        UUID id1 = variant1.getId();
        balance1 = new StockBalance(UUID.randomUUID(), variant1, branchId, 8);

        StockOperation deductOp = new StockOperation(UUID.randomUUID(), StockOperationType.SALE_OUT,
                testUser.userId(), "SALE", "SALE", saleId.toString(), "Venta original", "corr-1");

        StockMovement deductMovement = new StockMovement(
                UUID.randomUUID(), deductOp, variant1, branchId, 10, -2, 8,
                "Camiseta", "Azul / M", "User", "Branch", null);

        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_RETURN))
                .thenReturn(Optional.empty());
        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_OUT))
                .thenReturn(Optional.of(deductOp));
        when(movementRepository.findByOperationId(deductOp.getId()))
                .thenReturn(List.of(deductMovement));
        when(balanceRepository.findByBranchIdAndVariantIdInForUpdate(branchId, List.of(id1)))
                .thenReturn(List.of(balance1));
        when(operationRepository.save(any(StockOperation.class))).thenAnswer(inv -> inv.getArgument(0));

        InventoryDtos.SaleStockReturnRequest request = new InventoryDtos.SaleStockReturnRequest(
                saleId, branchId, "BOL-0001", "Anulación por error de pago",
                List.of(new InventoryDtos.SaleStockItem(id1, 2))
        );

        InventoryDtos.SaleStockReturnResponse response = saleStockService.returnStock(request, "RET-KEY", testUser);

        assertThat(response).isNotNull();
        assertThat(response.saleId()).isEqualTo(saleId);
        assertThat(response.status()).isEqualTo("RETURNED");
        assertThat(balance1.getQuantity()).isEqualTo(10); // 8 + 2 = 10 restaurado

        verify(operationRepository, times(1)).save(any(StockOperation.class));
        verify(movementRepository, times(1)).save(any(StockMovement.class));
    }

    @Test
    @DisplayName("Devolución que excede la cantidad descontada originalmente es rechazada con 400 BAD_REQUEST")
    void returnStock_exceedingDeduction_throwsBadRequest() {
        UUID id1 = variant1.getId();
        StockOperation deductOp = new StockOperation(UUID.randomUUID(), StockOperationType.SALE_OUT,
                testUser.userId(), "SALE", "SALE", saleId.toString(), "Venta original", "corr-1");

        StockMovement deductMovement = new StockMovement(
                UUID.randomUUID(), deductOp, variant1, branchId, 10, -1, 9, // solo 1 descontado
                "Camiseta", "Azul / M", "User", "Branch", null);

        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_RETURN))
                .thenReturn(Optional.empty());
        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_OUT))
                .thenReturn(Optional.of(deductOp));
        when(movementRepository.findByOperationId(deductOp.getId()))
                .thenReturn(List.of(deductMovement));

        InventoryDtos.SaleStockReturnRequest request = new InventoryDtos.SaleStockReturnRequest(
                saleId, branchId, "BOL-0001", "Anulación",
                List.of(new InventoryDtos.SaleStockItem(id1, 2)) // intenta devolver 2
        );

        assertThatThrownBy(() -> saleStockService.returnStock(request, "RET-KEY-2", testUser))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiEx.getCode()).isEqualTo("INVALID_RETURN_QUANTITY");
                });
    }

    @Test
    @DisplayName("getOperationStatus retorna RETURNED si la venta fue anulada, o DEDUCTED si sigue confirmada")
    void getOperationStatus_returnsExpectedStatus() {
        StockOperation returnOp = new StockOperation(UUID.randomUUID(), StockOperationType.SALE_RETURN,
                testUser.userId(), "SALE", "SALE", saleId.toString(), "Devolución", "corr-1");
        StockOperation deductOp = new StockOperation(UUID.randomUUID(), StockOperationType.SALE_OUT,
                testUser.userId(), "SALE", "SALE", saleId.toString(), "Venta", "corr-2");

        // Caso 1: Tiene return
        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_RETURN))
                .thenReturn(Optional.of(returnOp));
        InventoryDtos.SaleOperationStatusResponse status1 = saleStockService.getOperationStatus(saleId, testUser);
        assertThat(status1.status()).isEqualTo("RETURNED");

        // Caso 2: Solo tiene deduct
        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_RETURN))
                .thenReturn(Optional.empty());
        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", saleId.toString(), StockOperationType.SALE_OUT))
                .thenReturn(Optional.of(deductOp));
        InventoryDtos.SaleOperationStatusResponse status2 = saleStockService.getOperationStatus(saleId, testUser);
        assertThat(status2.status()).isEqualTo("DEDUCTED");

        // Caso 3: No existe ninguna operación
        UUID otherSale = UUID.randomUUID();
        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", otherSale.toString(), StockOperationType.SALE_RETURN))
                .thenReturn(Optional.empty());
        when(operationRepository.findByReferenceTypeAndReferenceIdAndType("SALE", otherSale.toString(), StockOperationType.SALE_OUT))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> saleStockService.getOperationStatus(otherSale, testUser))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(apiEx.getCode()).isEqualTo("SALE_OPERATION_NOT_FOUND");
                });
    }

    @Test
    @DisplayName("Idempotencia: Misma clave y misma solicitud retorna respuesta cacheada sin re-descontar")
    void deductStock_idempotentReplay_returnsCachedResponse() throws Exception {
        UUID id1 = variant1.getId();
        InventoryDtos.SaleStockDeductionRequest request = new InventoryDtos.SaleStockDeductionRequest(
                saleId, branchId, "BOL-0001", "Venta mostrador",
                List.of(new InventoryDtos.SaleStockItem(id1, 2))
        );

        String payloadHash = idempotencyService.hashPayload(request);
        UUID opId = UUID.randomUUID();
        String cachedJson = "{\"operationId\":\"" + opId + "\",\"saleId\":\"" + saleId + "\",\"status\":\"DEDUCTED\",\"processedAt\":\"2026-11-20T10:00:00Z\"}";

        com.kiments.cataloginventory.shared.idempotency.IdempotencyRecord record =
                new com.kiments.cataloginventory.shared.idempotency.IdempotencyRecord(
                        UUID.randomUUID(), "IDEM-KEY-REPLAY", testUser.userId(),
                        "/api/v1/stock/sales/deduct", payloadHash, 200, cachedJson, Instant.now());

        when(idempotencyRepository.findByIdempotencyKeyAndEndpoint("IDEM-KEY-REPLAY", "/api/v1/stock/sales/deduct"))
                .thenReturn(Optional.of(record));

        InventoryDtos.SaleStockDeductionResponse response =
                saleStockService.deductStock(request, "IDEM-KEY-REPLAY", testUser);

        assertThat(response.operationId()).isEqualTo(opId);
        assertThat(response.status()).isEqualTo("DEDUCTED");

        // No se debe tocar balance ni crear operaciones
        verify(balanceRepository, never()).findByBranchIdAndVariantIdInForUpdate(any(), any());
        verify(operationRepository, never()).save(any());
    }

    @Test
    @DisplayName("Idempotencia: Misma clave con diferente solicitud genera conflicto 409 IDEMPOTENCY_CONFLICT")
    void deductStock_idempotencyConflict_throwsConflict() {
        InventoryDtos.SaleStockDeductionRequest request = new InventoryDtos.SaleStockDeductionRequest(
                saleId, branchId, "BOL-0001", "Venta mostrador",
                List.of(new InventoryDtos.SaleStockItem(variant1.getId(), 2))
        );

        com.kiments.cataloginventory.shared.idempotency.IdempotencyRecord record =
                new com.kiments.cataloginventory.shared.idempotency.IdempotencyRecord(
                        UUID.randomUUID(), "IDEM-KEY-CONFLICT", testUser.userId(),
                        "/api/v1/stock/sales/deduct", "DIFFERENT_HASH", 200, "{}", Instant.now());

        when(idempotencyRepository.findByIdempotencyKeyAndEndpoint("IDEM-KEY-CONFLICT", "/api/v1/stock/sales/deduct"))
                .thenReturn(Optional.of(record));

        assertThatThrownBy(() -> saleStockService.deductStock(request, "IDEM-KEY-CONFLICT", testUser))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("IDEMPOTENCY_CONFLICT");
                });
    }
}
