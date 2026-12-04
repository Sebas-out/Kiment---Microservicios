package com.kiments.salescustomers.sales;

import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.DocumentType;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.idempotency.IdempotencyRecord;
import com.kiments.salescustomers.idempotency.IdempotencyService;
import com.kiments.salescustomers.numbering.service.NumberingService;
import com.kiments.salescustomers.payments.domain.PaymentMethod;
import com.kiments.salescustomers.payments.domain.PaymentMethodKind;
import com.kiments.salescustomers.payments.repository.BranchPaymentMethodSettingRepository;
import com.kiments.salescustomers.payments.repository.PaymentMethodRepository;
import com.kiments.salescustomers.ports.auth.AuthClientPort;
import com.kiments.salescustomers.ports.billing.BillingClientPort;
import com.kiments.salescustomers.ports.catalog.CatalogClientPort;
import com.kiments.salescustomers.ports.inventory.InventoryClientPort;
import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.sales.repository.*;
import com.kiments.salescustomers.sales.service.SaleCalculationService;
import com.kiments.salescustomers.sales.service.SaleService;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.security.CurrentUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SaleServiceTest {

    @Mock private SaleRepository saleRepository;
    @Mock private SaleItemRepository itemRepository;
    @Mock private SalePaymentRepository paymentRepository;
    @Mock private SalePaymentCorrectionRepository paymentCorrectionRepository;
    @Mock private SaleOperationRepository operationRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private PaymentMethodRepository paymentMethodRepository;
    @Mock private BranchPaymentMethodSettingRepository branchPaymentSettingRepository;
    @Mock private SaleCalculationService calculationService;
    @Mock private NumberingService numberingService;
    @Mock private InventoryClientPort inventoryClient;
    @Mock private BillingClientPort billingClient;
    @Mock private AuthClientPort authClient;
    @Mock private BranchSecurityService securityService;
    @Mock private IdempotencyService idempotencyService;
    @Mock private AuditService auditService;

    private SaleService saleService;
    private com.kiments.salescustomers.sales.service.SaleConfirmationTxService confirmationTxService;
    private CurrentUser cashierUser;
    private UUID branchId;

    @BeforeEach
    void setUp() {
        confirmationTxService = new com.kiments.salescustomers.sales.service.SaleConfirmationTxService(
                saleRepository, operationRepository, numberingService, securityService, billingClient, auditService
        );

        saleService = new SaleService(
                saleRepository, itemRepository, paymentRepository, paymentCorrectionRepository,
                operationRepository, customerRepository, paymentMethodRepository, branchPaymentSettingRepository,
                calculationService, numberingService, inventoryClient, billingClient, authClient,
                securityService, idempotencyService, auditService, confirmationTxService
        );

        branchId = UUID.randomUUID();
        cashierUser = new CurrentUser(UUID.randomUUID(), "VENTAS", Set.of("SALE_CREATE"), branchId, null);
    }

    @Test
    @DisplayName("Debe rechazar la emisión de Factura o Boleta si el servicio de Facturación no está disponible")
    void testRejectFiscalEmissionWithoutBilling() {
        UUID saleId = UUID.randomUUID();
        Customer customer = new Customer(UUID.randomUUID(), "EMPRESA S.A.C.", DocumentType.RUC, "20123456789", null, null, "Lima", true, false, "SYS");

        Sale sale = new Sale(
                saleId, "ORD-1", SaleDocumentType.FACTURA, branchId, "Sucursal 1",
                cashierUser.userId(), "Vendedor 1", customer, "EMPRESA S.A.C.", "RUC", "20123456789",
                "Lima", null, null, new BigDecimal("100.00"), DiscountType.NONE, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("100.00"), null, null
        );

        when(idempotencyService.computeHash(any())).thenReturn("hash-1");
        when(idempotencyService.find("key-1")).thenReturn(Optional.empty());
        when(saleRepository.findWithItemsById(saleId)).thenReturn(Optional.of(sale));
        when(billingClient.isAvailable()).thenReturn(false);

        // Pago completo registrado
        PaymentMethod pm = new PaymentMethod(UUID.randomUUID(), "EFECTIVO", "Efectivo", null, PaymentMethodKind.CASH, true);
        SalePayment payment = new SalePayment(UUID.randomUUID(), sale, pm, "EFECTIVO", "Efectivo", "CASH", null, new BigDecimal("100.00"), null, null, null, null, null);
        sale.getPayments().add(payment);

        ApiException ex = assertThrows(ApiException.class, () -> saleService.confirm(saleId, "key-1", cashierUser, "Bearer test"));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertEquals("BILLING_SERVICE_UNAVAILABLE", ex.getErrorCode());

        // Asegurarse de que NUNCA se llamó a descontar inventario
        verify(inventoryClient, never()).deductStock(any(), any(), any());
    }

    @Test
    @DisplayName("Cuando Inventario falla o no tiene implementado el endpoint de descuento, la venta permanece recuperable y no se confirma")
    void testInventoryFailureKeepsSaleInRecoverableState() {
        UUID saleId = UUID.randomUUID();
        Customer customer = new Customer(UUID.randomUUID(), "Cliente", DocumentType.SIN_DOCUMENTO, null, null, null, null, true, true, "SYS");

        Sale sale = new Sale(
                saleId, "ORD-2", SaleDocumentType.NOTA_DE_VENTA, branchId, "Sucursal 1",
                cashierUser.userId(), "Vendedor 1", customer, "Cliente", "SIN_DOCUMENTO", null,
                null, null, null, new BigDecimal("50.00"), DiscountType.NONE, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("50.00"), null, null
        );

        // Línea de venta
        SaleItem item = new SaleItem(UUID.randomUUID(), sale, 1, UUID.randomUUID(), UUID.randomUUID(), "P1", "SKU1", "C", "T", 1, PriceType.REGULAR, new BigDecimal("50.00"), new BigDecimal("50.00"), BigDecimal.ZERO, new BigDecimal("50.00"));
        sale.getItems().add(item);

        // Pago completo
        PaymentMethod pm = new PaymentMethod(UUID.randomUUID(), "EFECTIVO", "Efectivo", null, PaymentMethodKind.CASH, true);
        SalePayment payment = new SalePayment(UUID.randomUUID(), sale, pm, "EFECTIVO", "Efectivo", "CASH", null, new BigDecimal("50.00"), null, null, null, null, null);
        sale.getPayments().add(payment);

        when(idempotencyService.computeHash(any())).thenReturn("hash-2");
        when(idempotencyService.find("key-2")).thenReturn(Optional.empty());
        when(saleRepository.findWithItemsById(saleId)).thenReturn(Optional.of(sale));
        when(saleRepository.findById(saleId)).thenReturn(Optional.of(sale));

        // Simular que Inventario arroja INVENTORY_CONTRACT_UNAVAILABLE
        when(inventoryClient.deductStock(any(), any(), any())).thenThrow(
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_CONTRACT_UNAVAILABLE", "Endpoint no implementado en MS-02")
        );

        ApiException ex = assertThrows(ApiException.class, () -> saleService.confirm(saleId, "key-2", cashierUser, "Bearer test"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertEquals("INVENTORY_CONTRACT_UNAVAILABLE", ex.getErrorCode());

        // La venta no debe quedar en CONFIRMED
        assertNotEquals(CommercialStatus.CONFIRMED, sale.getCommercialStatus());
        assertEquals(InventoryStatus.FAILED, sale.getInventoryStatus());

        // No se debe haber emitido correlativo de serie
        verify(numberingService, never()).nextCorrelative(any(), any());
    }

    @Test
    @DisplayName("Debe retornar respuesta previa si la misma clave de idempotencia se reenvía con el mismo contenido")
    void testIdempotentConfirmationReturnsCachedResponse() {
        UUID saleId = UUID.randomUUID();
        Customer customer = new Customer(UUID.randomUUID(), "Cliente", DocumentType.SIN_DOCUMENTO, null, null, null, null, true, true, "SYS");
        Sale sale = new Sale(
                saleId, "ORD-3", SaleDocumentType.NOTA_DE_VENTA, branchId, "Sucursal 1",
                cashierUser.userId(), "Vendedor 1", customer, "Cliente", "SIN_DOCUMENTO", null,
                null, null, null, new BigDecimal("50.00"), DiscountType.NONE, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("50.00"), null, null
        );
        sale.setCommercialStatus(CommercialStatus.CONFIRMED);

        when(idempotencyService.computeHash(saleId.toString())).thenReturn("hash-idemp");
        IdempotencyRecord savedRecord = new IdempotencyRecord(UUID.randomUUID(), "key-idemp", "Sale", saleId.toString(), "hash-idemp", 200, "{}", Instant.now());
        when(idempotencyService.find("key-idemp")).thenReturn(Optional.of(savedRecord));
        when(saleRepository.findWithItemsById(saleId)).thenReturn(Optional.of(sale));

        SaleDtos.SaleResponse response = saleService.confirm(saleId, "key-idemp", cashierUser, "Bearer test");

        assertNotNull(response);
        assertEquals(saleId, response.id());
        verify(inventoryClient, never()).deductStock(any(), any(), any());
    }

    @Test
    @DisplayName("createDraft asigna orderSequence desde secuencia y resuelve sellerName real desde Auth")
    void testCreateDraftAssignsOrderSequenceAndSellerNameFromAuth() {
        UUID variantId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        Customer customer = new Customer(customerId, "Cliente Uno", DocumentType.DNI, "12345678", "999888777", null, null, true, false, "SYS");
        var variant = new com.kiments.salescustomers.ports.catalog.CatalogClientPort.VariantSnapshot(
                variantId, productId, "Polo Kiments", "Negro", "#000000", "M", "SKU-1", null,
                new BigDecimal("45.00"), new BigDecimal("35.00"), true, 10, java.util.Map.of()
        );
        var calcResult = new SaleCalculationService.CalculationResult(
                new BigDecimal("45.00"), DiscountType.NONE, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("45.00"),
                List.of(new SaleCalculationService.CalculatedLine(variant, 1, PriceType.REGULAR, new BigDecimal("45.00"), new BigDecimal("45.00"), BigDecimal.ZERO, new BigDecimal("45.00")))
        );

        when(securityService.resolveBranchScope(branchId)).thenReturn(branchId);
        when(authClient.getBranch(branchId, "Bearer test"))
                .thenReturn(new AuthClientPort.BranchInfo(branchId, "SUC01", "Tienda Centro", "Lima", "VENTA", true));
        when(authClient.getCurrentUserProfile("Bearer test"))
                .thenReturn(new AuthClientPort.AuthUserProfile(cashierUser.userId(), "María", "Quispe", "maria@kiments.pe", "VENTAS", true, branchId, List.of("SALE_CREATE")));
        when(customerRepository.findByIdAndDeletedAtIsNull(customerId)).thenReturn(Optional.of(customer));
        when(calculationService.calculateSale(any(), any(), any(), eq(branchId), eq("Bearer test"))).thenReturn(calcResult);
        when(saleRepository.nextOrderSequence()).thenReturn(17L);
        when(saleRepository.save(any(Sale.class))).thenAnswer(inv -> inv.getArgument(0));

        SaleDtos.CreateSale req = new SaleDtos.CreateSale(
                branchId, customerId, SaleDocumentType.NOTA_DE_VENTA, "NV01",
                List.of(new SaleDtos.CreateSaleItem(variantId, 1, PriceType.REGULAR)),
                DiscountType.NONE, BigDecimal.ZERO, List.of(), null, null
        );

        SaleDtos.SaleResponse created = saleService.createDraft(req, cashierUser, "Bearer test");

        assertNotNull(created);
        assertEquals(17L, created.orderSequence());
        assertNotNull(created.orderNumber());
        assertTrue(created.orderNumber().startsWith("ORD-"));
        assertEquals("María Quispe", created.sellerName());
        assertEquals("Tienda Centro", created.branchName());
        assertEquals(cashierUser.userId(), created.sellerId());
        assertEquals(branchId, created.branchId());
    }
}
