package com.kiments.salescustomers.quotations;

import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.DocumentType;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.idempotency.IdempotencyService;
import com.kiments.salescustomers.numbering.service.NumberingService;
import com.kiments.salescustomers.ports.auth.AuthClientPort;
import com.kiments.salescustomers.ports.catalog.CatalogClientPort;
import com.kiments.salescustomers.quotations.domain.Quotation;
import com.kiments.salescustomers.quotations.domain.QuotationStatus;
import com.kiments.salescustomers.quotations.dto.QuotationDtos;
import com.kiments.salescustomers.quotations.repository.QuotationItemRepository;
import com.kiments.salescustomers.quotations.repository.QuotationRepository;
import com.kiments.salescustomers.quotations.service.QuotationService;
import com.kiments.salescustomers.quotations.service.QuotationTxService;
import com.kiments.salescustomers.sales.domain.DiscountType;
import com.kiments.salescustomers.sales.domain.PriceType;
import com.kiments.salescustomers.sales.domain.SaleDocumentType;
import com.kiments.salescustomers.sales.dto.SaleDtos;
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
class QuotationServiceTest {

    @Mock private QuotationRepository quotationRepository;
    @Mock private QuotationItemRepository quotationItemRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private NumberingService numberingService;
    @Mock private CatalogClientPort catalogClient;
    @Mock private AuthClientPort authClient;
    @Mock private BranchSecurityService securityService;
    @Mock private SaleService saleService;
    @Mock private com.kiments.salescustomers.sales.repository.SaleRepository saleRepository;
    @Mock private com.kiments.salescustomers.sales.service.SaleConfirmationTxService saleConfirmationTxService;
    @Mock private QuotationTxService quotationTxService;
    @Mock private IdempotencyService idempotencyService;
    @Mock private AuditService auditService;

    private QuotationService quotationService;
    private CurrentUser salesUser;
    private UUID branchId;

    @BeforeEach
    void setUp() {
        quotationService = new QuotationService(
                quotationRepository, quotationItemRepository, customerRepository,
                numberingService, catalogClient, authClient, securityService,
                saleService, saleRepository, saleConfirmationTxService, quotationTxService,
                idempotencyService, auditService
        );

        branchId = UUID.randomUUID();
        salesUser = new CurrentUser(UUID.randomUUID(), "VENTAS", Set.of("QUOTATION_CREATE", "SALE_CREATE"), branchId, null);
    }

    @Test
    @DisplayName("Debe rechazar la emisión de una cotización para el cliente genérico")
    void testRejectQuotationForGenericCustomer() {
        UUID genericCustomerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        Customer genericCustomer = new Customer(genericCustomerId, "Cliente Genérico", DocumentType.SIN_DOCUMENTO, null, null, null, null, true, true, "SYS");

        when(securityService.resolveBranchScope(any())).thenReturn(branchId);
        when(customerRepository.findByIdAndDeletedAtIsNull(genericCustomerId)).thenReturn(Optional.of(genericCustomer));

        QuotationDtos.CreateQuotation req = new QuotationDtos.CreateQuotation(
                genericCustomerId, branchId, null,
                List.of(new QuotationDtos.CreateItem(UUID.randomUUID(), 2, PriceType.REGULAR, null)),
                BigDecimal.ZERO, null
        );

        ApiException ex = assertThrows(ApiException.class, () -> quotationService.create(req, salesUser, "Bearer test"));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertEquals("GENERIC_CUSTOMER_NOT_ALLOWED_FOR_QUOTATION", ex.getErrorCode());
    }

    @Test
    @DisplayName("No debe permitir convertir una cotización que ya fue convertida previamente")
    void testCannotConvertAlreadyConvertedQuotation() {
        UUID quotationId = UUID.randomUUID();
        Customer customer = new Customer(UUID.randomUUID(), "Ana López", DocumentType.DNI, "10203040", "987654321", null, null, true, false, "SYS");

        Quotation quotation = new Quotation(
                quotationId, "COT01-00000001", "COT01", customer, "Ana López", "DNI", "10203040",
                "987654321", null, null, branchId, "Sucursal 1", salesUser.userId(), "Vendedor 1",
                new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("100.00"), null
        );
        quotation.setStatus(QuotationStatus.CONVERTED);

        when(idempotencyService.find("key-convert")).thenReturn(Optional.empty());
        when(idempotencyService.computeHash(any())).thenReturn("hash-convert");
        when(quotationRepository.findById(quotationId)).thenReturn(Optional.of(quotation));

        QuotationDtos.ConvertQuotationRequest req = new QuotationDtos.ConvertQuotationRequest(
                SaleDocumentType.NOTA_DE_VENTA, null,
                List.of(new SaleDtos.CreateSalePayment(UUID.randomUUID(), new BigDecimal("100.00"), null, null, null, null, null)),
                null
        );

        ApiException ex = assertThrows(ApiException.class, () ->
                quotationService.convertToSale(quotationId, req, "key-convert", salesUser, "Bearer test")
        );

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("QUOTATION_NOT_ACTIVE", ex.getErrorCode());
    }

    @Test
    @DisplayName("Conversión de cotización: al reintentar, si ya existía un borrador de venta previo, lo reutiliza y no crea otro")
    void testConvertToSaleReusesExistingDraftSaleOnRetry() {
        UUID quotationId = UUID.randomUUID();
        Customer customer = new Customer(UUID.randomUUID(), "Ana López", DocumentType.DNI, "10203040", "987654321", null, null, true, false, "SYS");

        Quotation quotation = new Quotation(
                quotationId, "COT01-00000002", "COT01", customer, "Ana López", "DNI", "10203040",
                "987654321", null, null, branchId, "Sucursal 1", salesUser.userId(), "Vendedor 1",
                new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("100.00"), null
        );
        quotation.setStatus(QuotationStatus.ACTIVE);

        UUID existingSaleId = UUID.randomUUID();
        com.kiments.salescustomers.sales.domain.Sale existingDraftSale = new com.kiments.salescustomers.sales.domain.Sale(
                existingSaleId, "ORD-EXISTING", SaleDocumentType.NOTA_DE_VENTA, branchId, "Sucursal 1",
                salesUser.userId(), "Vendedor 1", customer, "Ana López", "DNI", "10203040",
                null, null, null, new BigDecimal("100.00"), DiscountType.NONE, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("100.00"), null, quotationId
        );
        existingDraftSale.setCommercialStatus(com.kiments.salescustomers.sales.domain.CommercialStatus.DRAFT);

        when(idempotencyService.find("key-convert-retry")).thenReturn(Optional.empty());
        when(idempotencyService.computeHash(any())).thenReturn("hash-convert-retry");
        when(quotationRepository.findById(quotationId)).thenReturn(Optional.of(quotation));
        when(saleRepository.findFirstByQuotationId(quotationId)).thenReturn(Optional.of(existingDraftSale));

        SaleDtos.SaleResponse mockConfirmed = new SaleDtos.SaleResponse(
                existingSaleId, "ORD-EXISTING", 42L, "NV01", "NV01-00000050", SaleDocumentType.NOTA_DE_VENTA,
                com.kiments.salescustomers.sales.domain.CommercialStatus.CONFIRMED,
                com.kiments.salescustomers.sales.domain.InternalDocumentStatus.EMITTED,
                com.kiments.salescustomers.sales.domain.FiscalStatus.NOT_APPLICABLE,
                com.kiments.salescustomers.sales.domain.InventoryStatus.DEDUCTED,
                branchId, "Sucursal 1", salesUser.userId(), "Vendedor 1", customer.getId(),
                "Ana López", "DNI", "10203040", null, null, null,
                new BigDecimal("100.00"), DiscountType.NONE, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("100.00"),
                null, null, null, null, quotationId, List.of(), List.of(), Instant.now(), Instant.now(), 1L
        );
        when(saleService.confirm(eq(existingSaleId), eq("key-convert-retry-confirm"), any(), any())).thenReturn(mockConfirmed);

        QuotationDtos.ConvertQuotationRequest req = new QuotationDtos.ConvertQuotationRequest(
                SaleDocumentType.NOTA_DE_VENTA, null,
                List.of(new SaleDtos.CreateSalePayment(UUID.randomUUID(), new BigDecimal("100.00"), null, null, null, null, null)),
                null
        );

        SaleDtos.SaleResponse result = quotationService.convertToSale(quotationId, req, "key-convert-retry", salesUser, "Bearer test");

        assertNotNull(result);
        assertEquals(existingSaleId, result.id());
        verify(saleService).confirm(eq(existingSaleId), eq("key-convert-retry-confirm"), any(), any());
        verify(quotationTxService, never()).createSaleDraftFromQuotation(any(), any(), any(), any());
        verify(quotationTxService).markQuotationConverted(quotationId, existingSaleId, salesUser);
    }

    @Test
    @DisplayName("create resuelve el nombre real del vendedor desde Auth /auth/me")
    void testCreateResolvesRealSellerNameFromAuth() {
        UUID customerId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        Customer customer = new Customer(customerId, "Ana López", DocumentType.DNI, "10203040", "987654321", null, null, true, false, "SYS");
        var variant = new CatalogClientPort.VariantSnapshot(
                variantId, UUID.randomUUID(), "Casaca", "Azul", "#00F", "L", "SKU-C1", null,
                new BigDecimal("120.00"), new BigDecimal("100.00"), true, 5, java.util.Map.of()
        );

        when(securityService.resolveBranchScope(branchId)).thenReturn(branchId);
        when(customerRepository.findByIdAndDeletedAtIsNull(customerId)).thenReturn(Optional.of(customer));
        when(authClient.getBranch(branchId, "Bearer test"))
                .thenReturn(new AuthClientPort.BranchInfo(branchId, "SUC01", "Sucursal Miraflores", "Lima", "MIXTO", true));
        when(authClient.getCurrentUserProfile("Bearer test"))
                .thenReturn(new AuthClientPort.AuthUserProfile(salesUser.userId(), "Carlos", "Mendoza", "carlos@kiments.pe", "VENTAS", true, branchId, List.of("QUOTATION_CREATE")));
        when(numberingService.nextCorrelative(any(), any()))
                .thenReturn(new NumberingService.GeneratedNumber("COT01", 3L, "COT01-00000003"));
        when(catalogClient.getVariant(variantId, branchId, "Bearer test")).thenReturn(variant);
        when(quotationRepository.save(any(Quotation.class))).thenAnswer(inv -> inv.getArgument(0));

        QuotationDtos.CreateQuotation req = new QuotationDtos.CreateQuotation(
                customerId, branchId, "COT01",
                List.of(new QuotationDtos.CreateItem(variantId, 1, PriceType.REGULAR, null)),
                BigDecimal.ZERO, "Nota"
        );

        QuotationDtos.QuotationResponse res = quotationService.create(req, salesUser, "Bearer test");

        assertEquals("Carlos Mendoza", res.sellerName());
        assertEquals("Sucursal Miraflores", res.branchName());
    }

    @Test
    @DisplayName("update rechaza lista de items vacía y variantes duplicadas antes de abrir transacción")
    void testUpdateRejectsEmptyItemsAndDuplicateVariants() {
        UUID quotationId = UUID.randomUUID();
        UUID varId = UUID.randomUUID();

        QuotationDtos.UpdateQuotation emptyReq = new QuotationDtos.UpdateQuotation(null, null, List.of(), null, null, null);
        ApiException emptyEx = assertThrows(ApiException.class,
                () -> quotationService.update(quotationId, emptyReq, salesUser, "Bearer test"));
        assertEquals(HttpStatus.BAD_REQUEST, emptyEx.getStatus());
        assertEquals("EMPTY_QUOTATION_ITEMS", emptyEx.getErrorCode());

        QuotationDtos.UpdateQuotation dupReq = new QuotationDtos.UpdateQuotation(
                null, null,
                List.of(
                        new QuotationDtos.CreateItem(varId, 1, PriceType.REGULAR, null),
                        new QuotationDtos.CreateItem(varId, 2, PriceType.WHOLESALE, null)
                ),
                null, null, null
        );
        ApiException dupEx = assertThrows(ApiException.class,
                () -> quotationService.update(quotationId, dupReq, salesUser, "Bearer test"));
        assertEquals(HttpStatus.BAD_REQUEST, dupEx.getStatus());
        assertEquals("DUPLICATE_VARIANT_IN_ITEMS", dupEx.getErrorCode());

        verifyNoInteractions(quotationTxService);
        verifyNoInteractions(catalogClient);
    }
}
