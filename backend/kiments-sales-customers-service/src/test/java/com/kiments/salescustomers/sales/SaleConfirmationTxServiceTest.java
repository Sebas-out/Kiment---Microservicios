package com.kiments.salescustomers.sales;

import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.DocumentType;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.numbering.domain.SeriesDocumentType;
import com.kiments.salescustomers.numbering.dto.NumberingDtos;
import com.kiments.salescustomers.numbering.service.NumberingService;
import com.kiments.salescustomers.payments.domain.PaymentMethod;
import com.kiments.salescustomers.payments.domain.PaymentMethodKind;
import com.kiments.salescustomers.ports.billing.BillingClientPort;
import com.kiments.salescustomers.ports.inventory.InventoryClientPort;
import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.sales.repository.SaleOperationRepository;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.sales.service.SaleConfirmationTxService;
import com.kiments.salescustomers.sales.service.SalePreparationData;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SaleConfirmationTxServiceTest {

    @Mock private SaleRepository saleRepository;
    @Mock private SaleOperationRepository operationRepository;
    @Mock private NumberingService numberingService;
    @Mock private BranchSecurityService securityService;
    @Mock private BillingClientPort billingClient;
    @Mock private AuditService auditService;

    private SaleConfirmationTxService txService;
    private CurrentUser cashierUser;
    private UUID branchId;

    @BeforeEach
    void setUp() {
        txService = new SaleConfirmationTxService(
                saleRepository, operationRepository, numberingService, securityService, billingClient, auditService
        );
        branchId = UUID.randomUUID();
        cashierUser = new CurrentUser(UUID.randomUUID(), "VENTAS", Set.of("SALE_CREATE"), branchId, null);
    }

    @Test
    @DisplayName("Fase 1: prepareForConfirmation valida pagos y extrae snapshot sin lazy exceptions")
    void testPrepareForConfirmationSuccess() {
        UUID saleId = UUID.randomUUID();
        Customer customer = new Customer(UUID.randomUUID(), "Juan Pérez", DocumentType.DNI, "74859612", null, null, null, true, false, "SYS");

        Sale sale = new Sale(
                saleId, "ORD-100", SaleDocumentType.NOTA_DE_VENTA, branchId, "Sucursal 1",
                cashierUser.userId(), "Vendedor 1", customer, "Juan Pérez", "DNI", "74859612",
                null, null, null, new BigDecimal("80.00"), DiscountType.NONE, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("80.00"), null, null
        );

        SaleItem item = new SaleItem(UUID.randomUUID(), sale, 1, UUID.randomUUID(), UUID.randomUUID(), "P1", "SKU1", null, null, 2, PriceType.REGULAR, new BigDecimal("40.00"), new BigDecimal("80.00"), BigDecimal.ZERO, new BigDecimal("80.00"));
        sale.getItems().add(item);

        PaymentMethod pm = new PaymentMethod(UUID.randomUUID(), "EFECTIVO", "Efectivo", null, PaymentMethodKind.CASH, true);
        SalePayment payment = new SalePayment(UUID.randomUUID(), sale, pm, "EFECTIVO", "Efectivo", "CASH", null, new BigDecimal("80.00"), null, null, null, null, null);
        sale.getPayments().add(payment);

        when(saleRepository.findWithItemsById(saleId)).thenReturn(Optional.of(sale));
        when(saleRepository.save(any(Sale.class))).thenAnswer(inv -> inv.getArgument(0));

        SalePreparationData prep = txService.prepareForConfirmation(saleId, cashierUser);

        assertNotNull(prep);
        assertEquals(saleId, prep.saleId());
        assertEquals(CommercialStatus.CONFIRMING, sale.getCommercialStatus());
        assertEquals(1, prep.stockItems().size());
        assertEquals(2, prep.stockItems().get(0).quantity());
        verify(securityService).enforceSaleAccess(any());
    }

    @Test
    @DisplayName("Fase 1: prepareForConfirmation rechaza si los pagos no coinciden con el total")
    void testPrepareForConfirmationRejectsMismatchedPayments() {
        UUID saleId = UUID.randomUUID();
        Customer customer = new Customer(UUID.randomUUID(), "Juan Pérez", DocumentType.DNI, "74859612", null, null, null, true, false, "SYS");

        Sale sale = new Sale(
                saleId, "ORD-101", SaleDocumentType.NOTA_DE_VENTA, branchId, "Sucursal 1",
                cashierUser.userId(), "Vendedor 1", customer, "Juan Pérez", "DNI", "74859612",
                null, null, null, new BigDecimal("100.00"), DiscountType.NONE, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("100.00"), null, null
        );

        // Pago incompleto (50 en lugar de 100)
        PaymentMethod pm = new PaymentMethod(UUID.randomUUID(), "EFECTIVO", "Efectivo", null, PaymentMethodKind.CASH, true);
        SalePayment payment = new SalePayment(UUID.randomUUID(), sale, pm, "EFECTIVO", "Efectivo", "CASH", null, new BigDecimal("50.00"), null, null, null, null, null);
        sale.getPayments().add(payment);

        when(saleRepository.findWithItemsById(saleId)).thenReturn(Optional.of(sale));

        ApiException ex = assertThrows(ApiException.class, () -> txService.prepareForConfirmation(saleId, cashierUser));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertEquals("PAYMENT_AMOUNT_MISMATCH", ex.getErrorCode());
        assertNotEquals(CommercialStatus.CONFIRMING, sale.getCommercialStatus());
    }

    @Test
    @DisplayName("Fase 3: finalizeConfirmation asigna correlativo único y no quema números en reintentos")
    void testFinalizeConfirmationDoesNotDuplicateCorrelativeOnRetry() {
        UUID saleId = UUID.randomUUID();
        Customer customer = new Customer(UUID.randomUUID(), "Juan Pérez", DocumentType.DNI, "74859612", null, null, null, true, false, "SYS");

        Sale sale = new Sale(
                saleId, "ORD-102", SaleDocumentType.NOTA_DE_VENTA, branchId, "Sucursal 1",
                cashierUser.userId(), "Vendedor 1", customer, "Juan Pérez", "DNI", "74859612",
                null, null, null, new BigDecimal("50.00"), DiscountType.NONE, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("50.00"), null, null
        );
        UUID quotationId=UUID.randomUUID();
        org.springframework.test.util.ReflectionTestUtils.setField(sale,"quotationId",quotationId);
        var quote=mock(com.kiments.salescustomers.quotations.domain.Quotation.class);
        var quotes=mock(com.kiments.salescustomers.quotations.repository.QuotationRepository.class);
        when(quotes.findById(quotationId)).thenReturn(Optional.of(quote));
        org.springframework.test.util.ReflectionTestUtils.setField(txService,"quotations",quotes);
        sale.setSeriesCode("NV01");
        sale.setCommercialStatus(CommercialStatus.CONFIRMING);

        when(saleRepository.findWithItemsById(saleId)).thenReturn(Optional.of(sale));
        when(saleRepository.save(any(Sale.class))).thenAnswer(inv -> inv.getArgument(0));
        when(numberingService.nextCorrelative(eq(SeriesDocumentType.NOTA_DE_VENTA), eq("NV01")))
                .thenReturn(new NumberingService.GeneratedNumber("NV01", 1, "NV01-00000001"));

        InventoryClientPort.SaleStockDeductionResponse deductResp = new InventoryClientPort.SaleStockDeductionResponse(
                UUID.randomUUID(), saleId, "DEDUCTED", Instant.now()
        );

        SaleDtos.SaleResponse firstResult = txService.finalizeConfirmation(saleId, deductResp, "key-1", cashierUser);
        assertEquals("NV01-00000001", firstResult.documentNumber());
        verify(quote).setConvertedSaleId(saleId);
        verify(quote).setStatus(com.kiments.salescustomers.quotations.domain.QuotationStatus.CONVERTED);
        verify(quotes).save(quote);

        assertEquals(CommercialStatus.CONFIRMED, firstResult.commercialStatus());
        assertEquals(InventoryStatus.DEDUCTED, firstResult.inventoryStatus());
        verify(numberingService, times(1)).nextCorrelative(any(), any());

        // Reintento de finalización: si ya tiene documentNumber no debe invocar nextCorrelative de nuevo
        SaleDtos.SaleResponse retryResult = txService.finalizeConfirmation(saleId, deductResp, "key-1", cashierUser);
        assertEquals("NV01-00000001", retryResult.documentNumber());
        verify(numberingService, times(1)).nextCorrelative(any(), any()); // Sigue siendo 1 invocación
    }

    @Test
    @DisplayName("recordOperationFailure revierte estado a DRAFT y FAILED permitiendo recuperación")
    void testRecordOperationFailureRevertsToDraft() {
        UUID saleId = UUID.randomUUID();
        Customer customer = new Customer(UUID.randomUUID(), "Juan Pérez", DocumentType.DNI, "74859612", null, null, null, true, false, "SYS");

        Sale sale = new Sale(
                saleId, "ORD-103", SaleDocumentType.NOTA_DE_VENTA, branchId, "Sucursal 1",
                cashierUser.userId(), "Vendedor 1", customer, "Juan Pérez", "DNI", "74859612",
                null, null, null, new BigDecimal("50.00"), DiscountType.NONE, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("50.00"), null, null
        );
        sale.setCommercialStatus(CommercialStatus.CONFIRMING);

        when(saleRepository.findById(saleId)).thenReturn(Optional.of(sale));

        txService.recordOperationFailure(saleId, SaleOperationType.INVENTORY_DEDUCT, "MS-02", "key-fail", "Timeout Inventario");

        assertEquals(CommercialStatus.DRAFT, sale.getCommercialStatus());
        assertEquals(InventoryStatus.FAILED, sale.getInventoryStatus());
        verify(operationRepository).save(any(SaleOperation.class));
        verify(saleRepository).save(sale);
    }
}
