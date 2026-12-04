package com.kiments.salescustomers.customers;

import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.CustomerNormalizer;
import com.kiments.salescustomers.customers.domain.CustomerSortOption;
import com.kiments.salescustomers.customers.domain.DocumentType;
import com.kiments.salescustomers.customers.dto.CustomerDtos;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.customers.service.CustomerService;
import com.kiments.salescustomers.customers.service.CustomerTxService;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.sales.service.SaleConfirmationTxService;
import com.kiments.salescustomers.security.CurrentUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private SaleRepository saleRepository;

    @Mock
    private SaleConfirmationTxService saleConfirmationTxService;

    private CustomerTxService customerTxService;
    private CustomerService customerService;
    private CurrentUser adminUser;

    @BeforeEach
    void setUp() {
        customerTxService = new CustomerTxService(customerRepository);
        customerService = new CustomerService(customerRepository, saleRepository, customerTxService, saleConfirmationTxService);
        adminUser = new CurrentUser(UUID.randomUUID(), "ADMIN", Set.of("CUSTOMER_WRITE", "CUSTOMER_READ"), null, null);
    }

    @Test
    @DisplayName("El cliente genérico no puede ser eliminado")
    void testGenericCustomerCannotBeDeleted() {
        UUID genericId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        Customer genericCustomer = new Customer(genericId, "Cliente Genérico", DocumentType.SIN_DOCUMENTO, null, null, null, null, true, true, "SYSTEM");

        when(customerRepository.findByIdAndDeletedAtIsNull(genericId)).thenReturn(Optional.of(genericCustomer));

        ApiException ex = assertThrows(ApiException.class, () -> customerService.delete(genericId, adminUser));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertEquals("GENERIC_CUSTOMER_CANNOT_BE_DELETED", ex.getErrorCode());
        verify(customerRepository, never()).save(any());
    }

    @Test
    @DisplayName("El cliente genérico no puede ser modificado")
    void testGenericCustomerCannotBeModified() {
        UUID genericId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        Customer genericCustomer = new Customer(genericId, "Cliente Genérico", DocumentType.SIN_DOCUMENTO, null, null, null, null, true, true, "SYSTEM");

        when(customerRepository.findByIdAndDeletedAtIsNull(genericId)).thenReturn(Optional.of(genericCustomer));

        CustomerDtos.Update updateReq = new CustomerDtos.Update("Nuevo Nombre", null, null, null, null, null);

        ApiException ex = assertThrows(ApiException.class, () -> customerService.update(genericId, updateReq, adminUser));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertEquals("GENERIC_CUSTOMER_CANNOT_BE_MODIFIED", ex.getErrorCode());
    }

    @Test
    @DisplayName("Rechazar creación si el número de documento normalizado ya está registrado")
    void testDuplicateDocumentNumberRejected() {
        CustomerDtos.Create request = new CustomerDtos.Create("Juan Pérez", DocumentType.CE, " ab 123456 ", null, null, null, true);
        when(customerRepository.findActiveByNormalizedDocument(DocumentType.CE, "AB123456"))
                .thenReturn(Optional.of(new Customer()));

        ApiException ex = assertThrows(ApiException.class, () -> customerService.create(request, adminUser));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("DOCUMENT_NUMBER_DUPLICATE", ex.getErrorCode());
    }

    @Test
    @DisplayName("Traducir violación concurrente de unicidad de documento en PostgreSQL a HTTP 409")
    void testConcurrentDocumentDuplicateReturns409() {
        CustomerDtos.Create request = new CustomerDtos.Create("Juan Pérez", DocumentType.DNI, "12345678", null, null, null, true);
        when(customerRepository.findActiveByNormalizedDocument(DocumentType.DNI, "12345678"))
                .thenReturn(Optional.empty());
        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint uq_customers_doc_normalized"));

        ApiException ex = assertThrows(ApiException.class, () -> customerService.create(request, adminUser));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("DOCUMENT_NUMBER_DUPLICATE", ex.getErrorCode());
    }

    @Test
    @DisplayName("Edición rechaza documento duplicado y limpia número cuando cambia a SIN_DOCUMENTO")
    void testUpdateDocumentDuplicateAndClearSinDocumento() {
        UUID existingId = UUID.randomUUID();
        Customer existing = new Customer(existingId, "Ana", DocumentType.DNI, "87654321", null, null, null, true, false, "SYS");
        when(customerRepository.findByIdAndDeletedAtIsNull(existingId)).thenReturn(Optional.of(existing));
        when(customerRepository.existsActiveByNormalizedDocumentExcludingId(DocumentType.DNI, "12345678", existingId))
                .thenReturn(true);

        CustomerDtos.Update dupReq = new CustomerDtos.Update(null, DocumentType.DNI, "12345678", null, null, null);
        ApiException ex = assertThrows(ApiException.class, () -> customerService.update(existingId, dupReq, adminUser));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("DOCUMENT_NUMBER_DUPLICATE", ex.getErrorCode());

        // Cambiar a SIN_DOCUMENTO debe limpiar el documentNumber
        when(customerRepository.saveAndFlush(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));
        CustomerDtos.Update sinDocReq = new CustomerDtos.Update(null, DocumentType.SIN_DOCUMENTO, "87654321", null, null, null);
        CustomerDtos.Response updated = customerService.update(existingId, sinDocReq, adminUser);
        assertEquals(DocumentType.SIN_DOCUMENTO, updated.documentType());
        assertNull(updated.documentNumber());
    }

    @Test
    @DisplayName("Validar formato exacto de 8 dígitos para DNI")
    void testInvalidDniFormatRejected() {
        CustomerDtos.Create request = new CustomerDtos.Create("Juan Pérez", DocumentType.DNI, "12345", null, null, null, true);

        ApiException ex = assertThrows(ApiException.class, () -> customerService.create(request, adminUser));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("INVALID_DNI_FORMAT", ex.getErrorCode());
    }

    @Test
    @DisplayName("Validar formato exacto de 11 dígitos para RUC")
    void testInvalidRucFormatRejected() {
        CustomerDtos.Create request = new CustomerDtos.Create("Empresa S.A.C.", DocumentType.RUC, "2012345678", null, null, null, true);

        ApiException ex = assertThrows(ApiException.class, () -> customerService.create(request, adminUser));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("INVALID_RUC_FORMAT", ex.getErrorCode());
    }

    @Test
    @DisplayName("Quick customer: crea nuevo normalizando +51 y marca created=true")
    void testQuickCustomerCreateNormalizesPhone() {
        CustomerDtos.QuickCreate request = new CustomerDtos.QuickCreate("CLIENTE 940171614", "+51 940-171-614", null, null);
        when(customerRepository.findByPhoneNormalizedAndGenericFalseAndDeletedAtIsNullOrderByCreatedAtAscIdAsc("940171614"))
                .thenReturn(List.of());
        when(customerRepository.saveAndFlush(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));

        CustomerDtos.QuickResponse res = customerService.quickCreate(request, adminUser);
        assertTrue(res.created());
        assertFalse(res.reused());
        assertEquals("CREATED", res.resolution());
        assertEquals("940171614", res.phone());
        assertEquals(DocumentType.SIN_DOCUMENTO, res.documentType());
        assertNull(res.documentNumber());
    }

    @Test
    @DisplayName("Quick customer: reutiliza cliente rápido activo equivalente sin crear otro")
    void testQuickCustomerReusesActiveMatch() {
        Customer existing = new Customer(UUID.randomUUID(), "CLIENTE 940171614", DocumentType.SIN_DOCUMENTO, null, "940171614", null, null, true, false, "SYS");
        when(customerRepository.findByPhoneNormalizedAndGenericFalseAndDeletedAtIsNullOrderByCreatedAtAscIdAsc("940171614"))
                .thenReturn(List.of(existing));

        CustomerDtos.QuickCreate request = new CustomerDtos.QuickCreate("CLIENTE 940171614", "940 171 614", null, null);
        CustomerDtos.QuickResponse res = customerService.quickCreate(request, adminUser);

        assertEquals(existing.getId(), res.id());
        assertFalse(res.created());
        assertTrue(res.reused());
        assertEquals("REUSED", res.resolution());
        verify(customerRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Quick customer: informa 409 si existe cliente rápido inactivo sin reactivarlo silenciosamente")
    void testQuickCustomerRejectsInactiveMatchWithoutReactivation() {
        Customer inactive = new Customer(UUID.randomUUID(), "CLIENTE 940171614", DocumentType.SIN_DOCUMENTO, null, "940171614", null, null, false, false, "SYS");
        when(customerRepository.findByPhoneNormalizedAndGenericFalseAndDeletedAtIsNullOrderByCreatedAtAscIdAsc("940171614"))
                .thenReturn(List.of(inactive));

        CustomerDtos.QuickCreate request = new CustomerDtos.QuickCreate("CLIENTE 940171614", "940171614", null, null);
        ApiException ex = assertThrows(ApiException.class, () -> customerService.quickCreate(request, adminUser));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("INACTIVE_QUICK_CUSTOMER_EXISTS", ex.getErrorCode());
        assertTrue(ex.getExtensions().containsKey("existingCustomer"));
        verify(customerRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Quick customer: retorna 409 estructurado con candidatos cuando hay múltiples clientes con ese teléfono")
    void testQuickCustomerReturnsStructuredConflictWhenMultipleMatches() {
        Customer dup1 = new Customer(UUID.randomUUID(), "CLIENTE 940171614", DocumentType.SIN_DOCUMENTO, null, "940171614", null, null, true, false, "SYS");
        Customer dup2 = new Customer(UUID.randomUUID(), "CLIENTE 940171614", DocumentType.SIN_DOCUMENTO, null, "940171614", null, null, true, false, "SYS");
        when(customerRepository.findByPhoneNormalizedAndGenericFalseAndDeletedAtIsNullOrderByCreatedAtAscIdAsc("940171614"))
                .thenReturn(List.of(dup1, dup2));

        CustomerDtos.QuickCreate request = new CustomerDtos.QuickCreate("CLIENTE 940171614", "940171614", null, null);
        ApiException ex = assertThrows(ApiException.class, () -> customerService.quickCreate(request, adminUser));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("MULTIPLE_CUSTOMERS_WITH_PHONE", ex.getErrorCode());
        assertInstanceOf(List.class, ex.getExtensions().get("candidates"));
        assertEquals(2, ((List<?>) ex.getExtensions().get("candidates")).size());
        verify(customerRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Quick customer: permite crear cliente rápido si el único coincidente tiene documento distinto")
    void testQuickCustomerAllowedWhenIdentifiedCustomerSharesPhone() {
        Customer formal = new Customer(UUID.randomUUID(), "Carlos Dávila", DocumentType.DNI, "40506070", "940171614", null, null, true, false, "SYS");
        when(customerRepository.findByPhoneNormalizedAndGenericFalseAndDeletedAtIsNullOrderByCreatedAtAscIdAsc("940171614"))
                .thenReturn(List.of(formal));
        when(customerRepository.saveAndFlush(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));

        CustomerDtos.QuickCreate request = new CustomerDtos.QuickCreate("Rosa Dávila", "940171614", null, null);
        CustomerDtos.QuickResponse res = customerService.quickCreate(request, adminUser);

        assertTrue(res.created());
        assertEquals("940171614", res.phone());
    }

    @Test
    @DisplayName("Quick customer: recupera y reutiliza el cliente ganador ante inserción concurrente")
    void testQuickCustomerHandlesConcurrentInsertGracefully() {
        Customer winner = new Customer(UUID.randomUUID(), "CLIENTE 940171614", DocumentType.SIN_DOCUMENTO, null, "940171614", null, null, true, false, "SYS");
        when(customerRepository.findByPhoneNormalizedAndGenericFalseAndDeletedAtIsNullOrderByCreatedAtAscIdAsc("940171614"))
                .thenReturn(List.of())
                .thenReturn(List.of(winner));
        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key uq_customers_quick_phone"));

        CustomerDtos.QuickCreate request = new CustomerDtos.QuickCreate("CLIENTE 940171614", "940171614", null, null);
        CustomerDtos.QuickResponse res = customerService.quickCreate(request, adminUser);

        assertEquals(winner.getId(), res.id());
        assertFalse(res.created());
        assertTrue(res.reused());
        assertEquals("REUSED", res.resolution());
    }

    @Test
    @DisplayName("Validar lista blanca de ordenación y orden natural en español")
    void testSortOptionWhitelistAndSpanishNaturalKey() {
        assertEquals(CustomerSortOption.CREATED_AT_DESC, CustomerSortOption.resolve(null, null, null));
        assertEquals(CustomerSortOption.CREATED_AT_ASC, CustomerSortOption.resolve("createdAt", "asc", null));
        assertEquals(CustomerSortOption.NAME_ASC, CustomerSortOption.resolve("name", "asc", null));
        assertEquals(CustomerSortOption.NAME_DESC, CustomerSortOption.resolve("name", "desc", null));
        assertEquals(CustomerSortOption.NAME_ASC, CustomerSortOption.resolve(null, null, "asc"));

        ApiException badField = assertThrows(ApiException.class,
                () -> CustomerSortOption.resolve("name; DROP TABLE customers", "asc", null));
        assertEquals("INVALID_SORT_PARAMETER", badField.getErrorCode());

        ApiException badDir = assertThrows(ApiException.class,
                () -> CustomerSortOption.resolve("name", "sideways", null));
        assertEquals("INVALID_SORT_PARAMETER", badDir.getErrorCode());

        assertTrue(CustomerNormalizer.naturalSortKey("Cliente 2").compareTo(CustomerNormalizer.naturalSortKey("Cliente 10")) < 0);
        assertEquals(CustomerNormalizer.naturalSortKey("Ángel"), CustomerNormalizer.naturalSortKey("angel"));
        assertTrue(CustomerNormalizer.naturalSortKey("Nube").compareTo(CustomerNormalizer.naturalSortKey("Ñandú")) < 0);
        assertTrue(CustomerNormalizer.naturalSortKey("Ñandú").compareTo(CustomerNormalizer.naturalSortKey("Oso")) < 0);
    }
}
