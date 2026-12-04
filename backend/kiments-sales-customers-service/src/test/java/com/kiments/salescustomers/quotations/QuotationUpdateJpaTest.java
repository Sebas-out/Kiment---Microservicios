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
import com.kiments.salescustomers.quotations.domain.QuotationItem;
import com.kiments.salescustomers.quotations.domain.QuotationStatus;
import com.kiments.salescustomers.quotations.dto.QuotationDtos;
import com.kiments.salescustomers.quotations.repository.QuotationItemRepository;
import com.kiments.salescustomers.quotations.repository.QuotationRepository;
import com.kiments.salescustomers.quotations.service.QuotationService;
import com.kiments.salescustomers.quotations.service.QuotationTxService;
import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.sales.service.SaleConfirmationTxService;
import com.kiments.salescustomers.sales.service.SaleService;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.security.CurrentUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:kiments_quotation_update_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;INIT=CREATE SCHEMA IF NOT EXISTS sales",
        "spring.jpa.properties.hibernate.hbm2ddl.create_namespaces=true"
})
@Import({QuotationService.class, QuotationTxService.class, BranchSecurityService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class QuotationUpdateJpaTest {

    @Autowired private QuotationRepository quotationRepository;
    @Autowired private QuotationItemRepository quotationItemRepository;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private SaleRepository saleRepository;
    @Autowired private QuotationService quotationService;
    @Autowired private QuotationTxService quotationTxService;

    @MockitoBean private NumberingService numberingService;
    @MockitoBean private CatalogClientPort catalogClient;
    @MockitoBean private AuthClientPort authClient;
    @MockitoBean private SaleService saleService;
    @MockitoBean private SaleConfirmationTxService saleConfirmationTxService;
    @MockitoBean private IdempotencyService idempotencyService;
    @MockitoBean private AuditService auditService;

    private UUID branch1;
    private UUID branch2;
    private CurrentUser adminUser;
    private CurrentUser sellerUser;

    @BeforeEach
    void setUp() {
        saleRepository.deleteAll();
        quotationRepository.deleteAll();
        customerRepository.deleteAll();

        branch1 = UUID.randomUUID();
        branch2 = UUID.randomUUID();
        adminUser = new CurrentUser(UUID.randomUUID(), "ADMIN", Set.of("QUOTATION_CREATE", "QUOTATION_READ"), null, null, "Admin Kiments");
        sellerUser = new CurrentUser(UUID.randomUUID(), "VENTAS", Set.of("QUOTATION_CREATE", "QUOTATION_READ"), branch1, null, "Cajero Uno");

        setAuthenticatedUser(adminUser);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("PATCH solo observations conserva precios, items, totales y fecha de creación sin consultar Catálogo")
    void testUpdateObservationsOnlyPreservesPricesAndTotals() {
        Customer customer = saveCustomer("Cliente Formal", DocumentType.DNI, "12345678", "940111222", false);
        UUID var1 = UUID.randomUUID();
        Quotation quotation = saveQuotation("COT01-00000101", customer, branch1, "Sucursal 1", var1, 2, new BigDecimal("50.00"), new BigDecimal("10.00"), "Obs inicial");

        QuotationDtos.UpdateQuotation req = new QuotationDtos.UpdateQuotation("  Nueva observación de entrega  ");
        QuotationDtos.QuotationResponse updated = quotationService.update(quotation.getId(), req, adminUser, "Bearer token");

        assertEquals(quotation.getId(), updated.id());
        assertEquals("COT01-00000101", updated.quotationNumber());
        assertEquals("COT01", updated.seriesCode());
        assertEquals(quotation.getCreatedAt().truncatedTo(java.time.temporal.ChronoUnit.MILLIS),
                updated.createdAt().truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
        assertEquals("Nueva observación de entrega", updated.observations());
        assertEquals(new BigDecimal("100.00"), updated.subtotal());
        assertEquals(new BigDecimal("10.00"), updated.discountAmount());
        assertEquals(new BigDecimal("90.00"), updated.total());
        assertEquals(1, updated.items().size());
        assertEquals(new BigDecimal("50.00"), updated.items().get(0).unitPrice());
        assertTrue(updated.version() > quotation.getVersion());

        verifyNoInteractions(catalogClient);
        verify(auditService).log(eq("Quotation"), eq(quotation.getId()), eq("UPDATE"), any(), any());
    }

    @Test
    @DisplayName("PATCH tipo POS actualiza cliente rápido sin documento, sucursal autorizada, ítems, WHOLESALE y descuento recalculando en servidor")
    void testFullPosEditRecalculatesTotalsAndReplacesItemsAtomically() {
        Customer initialCustomer = saveCustomer("Cliente Inicial", DocumentType.DNI, "11112222", "940000001", false);
        Customer quickCustomer = saveCustomer("CLIENTE 940171614", DocumentType.SIN_DOCUMENTO, null, "940171614", false);

        UUID varOriginal = UUID.randomUUID();
        UUID varAdded = UUID.randomUUID();
        Quotation quotation = saveQuotation("COT01-00000102", initialCustomer, branch1, "Tienda 1", varOriginal, 1, new BigDecimal("50.00"), BigDecimal.ZERO, "Inicial");

        when(authClient.getBranch(branch2, "Bearer admin"))
                .thenReturn(new AuthClientPort.BranchInfo(branch2, "SUC2", "Tienda 2", "Lima", "MIXTO", true));
        when(catalogClient.getVariant(varOriginal, branch2, "Bearer admin"))
                .thenReturn(new CatalogClientPort.VariantSnapshot(
                        varOriginal, UUID.randomUUID(), "Polo Premium", "Negro", "#000", "M", "SKU-1", null,
                        new BigDecimal("60.00"), new BigDecimal("45.00"), true, 20, Map.of()
                ));
        when(catalogClient.getVariant(varAdded, branch2, "Bearer admin"))
                .thenReturn(new CatalogClientPort.VariantSnapshot(
                        varAdded, UUID.randomUUID(), "Gorra Urbana", "Azul", "#00F", "U", "SKU-2", null,
                        new BigDecimal("35.00"), new BigDecimal("28.00"), true, 15, Map.of()
                ));

        QuotationDtos.UpdateQuotation req = new QuotationDtos.UpdateQuotation(
                quickCustomer.getId(),
                branch2,
                List.of(
                        new QuotationDtos.CreateItem(varOriginal, 3, PriceType.WHOLESALE, "img1.jpg"),
                        new QuotationDtos.CreateItem(varAdded, 2, PriceType.REGULAR, "img2.jpg")
                ),
                new BigDecimal("15.00"),
                "   ",
                quotation.getVersion()
        );

        QuotationDtos.QuotationResponse updated = quotationService.update(quotation.getId(), req, adminUser, "Bearer admin");

        assertEquals(quickCustomer.getId(), updated.customerId());
        assertEquals("CLIENTE 940171614", updated.customerName());
        assertEquals("SIN_DOCUMENTO", updated.customerDocumentType());
        assertEquals("940171614", updated.customerPhone());

        assertEquals(branch2, updated.branchId());
        assertEquals("Tienda 2", updated.branchName());

        // 3 * 45.00 (WHOLESALE) + 2 * 35.00 (REGULAR) = 135.00 + 70.00 = 205.00; total = 205.00 - 15.00 = 190.00
        assertEquals(new BigDecimal("205.00"), updated.subtotal());
        assertEquals(new BigDecimal("15.00"), updated.discountAmount());
        assertEquals(new BigDecimal("190.00"), updated.total());
        assertNull(updated.observations());

        assertEquals(2, updated.items().size());
        assertEquals(1, updated.items().get(0).lineNumber());
        assertEquals(varOriginal, updated.items().get(0).variantId());
        assertEquals(PriceType.WHOLESALE, updated.items().get(0).priceType());
        assertEquals(new BigDecimal("135.00"), updated.items().get(0).subtotal());
        assertEquals(2, updated.items().get(1).lineNumber());
        assertEquals(varAdded, updated.items().get(1).variantId());
        assertEquals(new BigDecimal("70.00"), updated.items().get(1).subtotal());

        assertTrue(updated.version() > quotation.getVersion());
    }

    @Test
    @DisplayName("Rechaza edición con versión desactualizada (HTTP 409) y rechaza cliente genérico")
    void testRejectsStaleVersionAndGenericCustomer() {
        Customer customer = saveCustomer("Cliente Formal", DocumentType.DNI, "12345678", "940111222", false);
        Customer generic = saveCustomer("Cliente Genérico", DocumentType.SIN_DOCUMENTO, null, null, true);
        Quotation quotation = saveQuotation("COT01-00000103", customer, branch1, "Tienda 1", UUID.randomUUID(), 1, new BigDecimal("40.00"), BigDecimal.ZERO, null);

        QuotationDtos.UpdateQuotation staleReq = new QuotationDtos.UpdateQuotation(null, null, null, null, "Obs", quotation.getVersion() + 5);
        ApiException conflictEx = assertThrows(ApiException.class,
                () -> quotationService.update(quotation.getId(), staleReq, adminUser, "Bearer token"));
        assertEquals(HttpStatus.CONFLICT, conflictEx.getStatus());
        assertEquals("QUOTATION_VERSION_CONFLICT", conflictEx.getErrorCode());

        QuotationDtos.UpdateQuotation genericReq = new QuotationDtos.UpdateQuotation(generic.getId(), null, null, null, null, quotation.getVersion());
        ApiException genericEx = assertThrows(ApiException.class,
                () -> quotationService.update(quotation.getId(), genericReq, adminUser, "Bearer token"));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, genericEx.getStatus());
        assertEquals("GENERIC_CUSTOMER_NOT_ALLOWED_FOR_QUOTATION", genericEx.getErrorCode());
    }

    @Test
    @DisplayName("Rechaza editar cotizaciones CONVERTED, CANCELLED, EXPIRED o con conversión en curso")
    void testRejectsNonEditableStatusesAndActiveConversion() {
        Customer customer = saveCustomer("Cliente Formal", DocumentType.DNI, "22334455", "940222333", false);

        for (QuotationStatus status : List.of(QuotationStatus.CONVERTED, QuotationStatus.CANCELLED, QuotationStatus.EXPIRED)) {
            Quotation q = saveQuotation("COT01-ST-" + status, customer, branch1, "Tienda 1", UUID.randomUUID(), 1, new BigDecimal("50.00"), BigDecimal.ZERO, null);
            q.setStatus(status);
            quotationRepository.saveAndFlush(q);

            ApiException ex = assertThrows(ApiException.class,
                    () -> quotationService.update(q.getId(), new QuotationDtos.UpdateQuotation("Cambio"), adminUser, "Bearer token"));
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
            assertEquals("QUOTATION_NOT_EDITABLE", ex.getErrorCode());
        }

        Quotation converting = saveQuotation("COT01-CONV-001", customer, branch1, "Tienda 1", UUID.randomUUID(), 1, new BigDecimal("50.00"), BigDecimal.ZERO, null);
        Sale draftSale = new Sale(
                UUID.randomUUID(), "ORD-CONV-1", 999L, SaleDocumentType.NOTA_DE_VENTA, branch1, "Tienda 1",
                adminUser.userId(), "Admin", customer, customer.getName(), "DNI", "22334455",
                null, "940222333", null, new BigDecimal("50.00"), DiscountType.NONE, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("50.00"), null, converting.getId()
        );
        saleRepository.saveAndFlush(draftSale);
        var pending=quotationService.getById(converting.getId());
        assertEquals(QuotationStatus.ACTIVE,pending.status());
        assertEquals(draftSale.getId(),pending.convertedSaleId());
        var existingResponse=mock(com.kiments.salescustomers.sales.dto.SaleDtos.SaleResponse.class);
        when(saleService.getById(draftSale.getId())).thenReturn(existingResponse);
        var repeatedRequest=new QuotationDtos.ConvertQuotationRequest(SaleDocumentType.BOLETA,"B001",List.of(),null);
        assertSame(existingResponse,quotationTxService.createSaleDraftFromQuotation(converting.getId(),repeatedRequest,adminUser,"Bearer token"));
        verify(saleService,never()).createDraft(any(),any(),any());

        draftSale.setCommercialStatus(com.kiments.salescustomers.sales.domain.CommercialStatus.CONFIRMED);
        saleRepository.saveAndFlush(draftSale);
        assertEquals(QuotationStatus.CONVERTED,quotationService.getById(converting.getId()).status());


        ApiException convEx = assertThrows(ApiException.class,
                () -> quotationService.update(converting.getId(), new QuotationDtos.UpdateQuotation("Intento concurrente"), adminUser, "Bearer token"));
        assertEquals(HttpStatus.CONFLICT, convEx.getStatus());
        assertEquals("QUOTATION_CONVERSION_IN_PROGRESS", convEx.getErrorCode());
    }

    @Test
    @DisplayName("Usuario operativo no puede cambiar la cotización hacia otra sucursal (HTTP 403)")
    void testSellerCannotChangeToAnotherBranch() {
        Customer customer = saveCustomer("Cliente Formal", DocumentType.DNI, "33445566", "940333444", false);
        Quotation quotation = saveQuotation("COT01-BR-001", customer, branch1, "Tienda 1", UUID.randomUUID(), 1, new BigDecimal("40.00"), BigDecimal.ZERO, null);

        setAuthenticatedUser(sellerUser);

        QuotationDtos.UpdateQuotation req = new QuotationDtos.UpdateQuotation(null, branch2, null, null, null, quotation.getVersion());
        ApiException ex = assertThrows(ApiException.class,
                () -> quotationService.update(quotation.getId(), req, sellerUser, "Bearer seller"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("BRANCH_ACCESS_DENIED", ex.getErrorCode());
    }

    private void setAuthenticatedUser(CurrentUser user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of())
        );
    }

    private Customer saveCustomer(String name, DocumentType docType, String docNum, String phone, boolean generic) {
        Customer c = new Customer(UUID.randomUUID(), name, docType, docNum, phone, null, null, true, generic, "TEST");
        return customerRepository.saveAndFlush(c);
    }

    private Quotation saveQuotation(String number, Customer customer, UUID branchId, String branchName,
                                    UUID variantId, int qty, BigDecimal unitPrice, BigDecimal discount, String obs) {
        BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(qty));
        BigDecimal total = subtotal.subtract(discount);
        Quotation q = new Quotation(
                UUID.randomUUID(), number, "COT01", customer,
                customer.getName(), customer.getDocumentType().name(), customer.getDocumentNumber(),
                customer.getPhone(), customer.getEmail(), customer.getAddress(),
                branchId, branchName, adminUser.userId(), "Admin Kiments",
                subtotal, discount, total, obs
        );
        QuotationItem item = new QuotationItem(
                UUID.randomUUID(), q, 1, UUID.randomUUID(), variantId,
                "Producto Test", "SKU-TEST", "Rojo", "M", null,
                qty, PriceType.REGULAR, unitPrice, subtotal
        );
        q.getItems().add(item);
        return quotationRepository.saveAndFlush(q);
    }
}
