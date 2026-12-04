package com.kiments.salescustomers.customers;

import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.CustomerSortOption;
import com.kiments.salescustomers.customers.domain.DocumentType;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.customers.repository.CustomerSpecifications;
import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.sales.repository.SaleSpecifications;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:kiments_jpa_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;INIT=CREATE SCHEMA IF NOT EXISTS sales",
        "spring.jpa.properties.hibernate.hbm2ddl.create_namespaces=true"
})
class CustomerAndSalesJpaTest {

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private SaleRepository saleRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void initFunctionsAndSequences() {
        jdbcTemplate.execute("CREATE SCHEMA IF NOT EXISTS sales");
        jdbcTemplate.execute("CREATE SEQUENCE IF NOT EXISTS sales.sales_order_sequence_seq START WITH 1 INCREMENT BY 1");
        jdbcTemplate.execute(
                "CREATE ALIAS IF NOT EXISTS sales.customer_natural_sort_key FOR " +
                "\"com.kiments.salescustomers.customers.domain.CustomerNormalizer.naturalSortKey\""
        );
        saleRepository.deleteAll();
        customerRepository.deleteAll();
    }

    @Test
    @DisplayName("Ordenación nativa de clientes ordena todo el conjunto filtrado en español natural antes de paginar")
    void testNativeCustomerNaturalSortingBeforePagination() {
        Customer c1 = saveCustomer("Cliente 10", DocumentType.DNI, "10000001", "940000001", Instant.parse("2026-11-01T10:00:00Z"));
        Customer c2 = saveCustomer("Cliente 2", DocumentType.DNI, "10000002", "940000002", Instant.parse("2026-11-02T10:00:00Z"));
        Customer c3 = saveCustomer("Ángel", DocumentType.DNI, "10000003", "940000003", Instant.parse("2026-11-03T10:00:00Z"));
        Customer c4 = saveCustomer("alba", DocumentType.DNI, "10000004", "940000004", Instant.parse("2026-11-04T10:00:00Z"));
        Customer c5 = saveCustomer("Ñandú", DocumentType.DNI, "10000005", "940000005", Instant.parse("2026-11-05T10:00:00Z"));
        Customer c6 = saveCustomer("Nube", DocumentType.DNI, "10000006", "940000006", Instant.parse("2026-11-06T10:00:00Z"));
        Customer c7 = saveCustomer("Oso", DocumentType.DNI, "10000007", "940000007", Instant.parse("2026-11-07T10:00:00Z"));

        // Página 0 (tamaño 4) en NAME_ASC: debe ordenar los 7 antes de paginar -> [alba, Ángel, Cliente 2, Cliente 10]
        Page<Customer> page0Asc = customerRepository.findAll(
                CustomerSpecifications.filterAndSort(null, null, null, CustomerSortOption.NAME_ASC),
                PageRequest.of(0, 4, Sort.unsorted())
        );
        assertEquals(7, page0Asc.getTotalElements());
        assertEquals(List.of("alba", "Ángel", "Cliente 2", "Cliente 10"),
                page0Asc.getContent().stream().map(Customer::getName).toList());

        // Página 1 (tamaño 4) en NAME_ASC -> [Nube, Ñandú, Oso]
        Page<Customer> page1Asc = customerRepository.findAll(
                CustomerSpecifications.filterAndSort(null, null, null, CustomerSortOption.NAME_ASC),
                PageRequest.of(1, 4, Sort.unsorted())
        );
        assertEquals(List.of("Nube", "Ñandú", "Oso"),
                page1Asc.getContent().stream().map(Customer::getName).toList());

        // NAME_DESC -> [Oso, Ñandú, Nube, Cliente 10, Cliente 2, Ángel, alba]
        Page<Customer> allDesc = customerRepository.findAll(
                CustomerSpecifications.filterAndSort(null, null, null, CustomerSortOption.NAME_DESC),
                PageRequest.of(0, 10, Sort.unsorted())
        );
        assertEquals(List.of("Oso", "Ñandú", "Nube", "Cliente 10", "Cliente 2", "Ángel", "alba"),
                allDesc.getContent().stream().map(Customer::getName).toList());

        // Orden por defecto CREATED_AT_DESC (más recientes primero)
        Page<Customer> defaultOrder = customerRepository.findAll(
                CustomerSpecifications.filterAndSort(null, null, null, CustomerSortOption.CREATED_AT_DESC),
                PageRequest.of(0, 3, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")))
        );
        assertEquals(List.of(c7.getId(), c6.getId(), c5.getId()),
                defaultOrder.getContent().stream().map(Customer::getId).toList());

        // Filtro combinado con ordenación
        Page<Customer> filtered = customerRepository.findAll(
                CustomerSpecifications.filterAndSort("cliente", null, null, CustomerSortOption.NAME_ASC),
                PageRequest.of(0, 10, Sort.unsorted())
        );
        assertEquals(List.of(c2.getId(), c1.getId()),
                filtered.getContent().stream().map(Customer::getId).toList());

        // Desempate estable por id cuando los nombres normalizados empatan
        Customer tieA = saveCustomer("Cliente Empate", DocumentType.DNI, "10000011", "940000011", Instant.parse("2026-11-08T10:00:00Z"));
        Customer tieB = saveCustomer("cliente empate", DocumentType.DNI, "10000012", "940000012", Instant.parse("2026-11-08T10:00:00Z"));
        List<UUID> expectedTieIds = List.of(tieA.getId(), tieB.getId()).stream().sorted((a, b) -> a.toString().compareTo(b.toString())).toList();
        Page<Customer> tiePage = customerRepository.findAll(
                CustomerSpecifications.filterAndSort("empate", null, null, CustomerSortOption.NAME_ASC),
                PageRequest.of(0, 10, Sort.unsorted())
        );
        assertEquals(expectedTieIds, tiePage.getContent().stream().map(Customer::getId).toList());

        // Documentos normalizados excluyen eliminados y detectan mayúsculas/minúsculas
        Customer ce = saveCustomer("Doc CE", DocumentType.CE, " ab 123456 ", "940000099", Instant.now());
        assertTrue(customerRepository.findActiveByNormalizedDocument(DocumentType.CE, "AB123456").isPresent());
        assertFalse(customerRepository.existsActiveByNormalizedDocumentExcludingId(DocumentType.CE, "AB123456", ce.getId()));
        assertTrue(customerRepository.existsActiveByNormalizedDocumentExcludingId(DocumentType.CE, "AB123456", UUID.randomUUID()));
        ce.setDeletedAt(Instant.now());
        customerRepository.saveAndFlush(ce);
        assertTrue(customerRepository.findActiveByNormalizedDocument(DocumentType.CE, "AB123456").isEmpty());
    }

    @Test
    @DisplayName("Secuencia corta global de ventas y filtro específico por orderSequence y query")
    void testSaleOrderSequenceGenerationAndFiltering() {
        Customer customer = saveCustomer("Cliente Test", DocumentType.SIN_DOCUMENTO, null, "940171614", Instant.now());

        Long seq1 = saleRepository.nextOrderSequence();
        Long seq2 = saleRepository.nextOrderSequence();
        assertTrue(seq2 > seq1);

        Sale s1 = new Sale(
                UUID.randomUUID(), "ORD-20261201-111111", seq1, SaleDocumentType.NOTA_DE_VENTA,
                UUID.randomUUID(), "Sucursal 1", UUID.randomUUID(), "Ana Vendedora",
                customer, customer.getName(), "SIN_DOCUMENTO", null, null, "940171614", null,
                new BigDecimal("20.00"), DiscountType.NONE, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("20.00"), null, null
        );
        Sale s2 = new Sale(
                UUID.randomUUID(), "ORD-20261201-222222", seq2, SaleDocumentType.NOTA_DE_VENTA,
                UUID.randomUUID(), "Sucursal 1", UUID.randomUUID(), "Ana Vendedora",
                customer, customer.getName(), "SIN_DOCUMENTO", null, null, "940171614", null,
                new BigDecimal("35.00"), DiscountType.NONE, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("35.00"), null, null
        );
        saleRepository.saveAndFlush(s1);
        saleRepository.saveAndFlush(s2);

        List<Sale> byExactSeq = saleRepository.findAll(
                SaleSpecifications.filterHistory(null, null, seq2, null, null, null, null, null, null, null)
        );
        assertEquals(1, byExactSeq.size());
        assertEquals(s2.getId(), byExactSeq.get(0).getId());

        List<Sale> byShortQuery = saleRepository.findAll(
                SaleSpecifications.filterHistory("#" + seq1, null, null, null, null, null, null, null, null, null)
        );
        assertEquals(1, byShortQuery.size());
        assertEquals(s1.getId(), byShortQuery.get(0).getId());
    }

    @Test
    void excelUsesAllHistoryFiltersBeforeRenderingBothSheets() throws Exception {
        var customer=saveCustomer("Empresa prueba",DocumentType.SIN_DOCUMENTO,null,"940000111",Instant.now());
        var other=saveCustomer("Otra persona",DocumentType.SIN_DOCUMENTO,null,"940000112",Instant.now());
        var branch=UUID.randomUUID();var seller=UUID.randomUUID();
        for(int i=0;i<6;i++){
            var buyer=i==1?other:customer;
            var sale=new Sale(UUID.randomUUID(),"ORD-FILTER-"+i,100L+i,i==3?SaleDocumentType.BOLETA:SaleDocumentType.FACTURA,i==5?UUID.randomUUID():branch,"Sucursal",i==2?UUID.randomUUID():seller,"Vendedor",buyer,buyer.getName(),"SIN_DOCUMENTO",null,null,null,null,new BigDecimal("70.00"),DiscountType.NONE,BigDecimal.ZERO,BigDecimal.ZERO,new BigDecimal("70.00"),null,null);
            sale.setCommercialStatus(i==4?CommercialStatus.CANCELLED:CommercialStatus.CONFIRMED);saleRepository.saveAndFlush(sale);
        }
        var security=org.mockito.Mockito.mock(com.kiments.salescustomers.security.BranchSecurityService.class);
        org.mockito.Mockito.when(security.resolveBranchScope(branch)).thenReturn(branch);
        org.mockito.Mockito.when(security.resolveSellerScope(org.mockito.ArgumentMatchers.any())).thenAnswer(call->call.getArgument(0));
        var exporter=new com.kiments.salescustomers.reports.service.SalesExcelExportService(saleRepository,security);
        var today=java.time.LocalDate.now(com.kiments.salescustomers.reports.service.SalesExcelExportService.LIMA_ZONE);
        var filters=new com.kiments.salescustomers.reports.service.SalesExcelExportService.ExportFilters("Empresa",null,null,customer.getId(),seller,SaleDocumentType.FACTURA,CommercialStatus.CONFIRMED);
        try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(exporter.exportSalesExcel(branch,today,today,filters)))){
            var sheet=book.getSheet("Detalle Ventas");int saleRows=0;for(var row:sheet){var cell=row.getCell(0);if(cell!=null&&cell.getCellType()==org.apache.poi.ss.usermodel.CellType.NUMERIC){saleRows++;assertEquals(100,cell.getNumericCellValue());}}assertEquals(1,saleRows);
        }
        var exact=new com.kiments.salescustomers.reports.service.SalesExcelExportService.ExportFilters(null,"ORD-FILTER-0",100L,null,null,null,null);
        try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(exporter.exportSalesExcel(branch,today,today,exact)))){assertNotNull(book.getSheet("Items Venta"));}
    }

    private Customer saveCustomer(String name, DocumentType type, String docNum, String phone, Instant createdAt) {
        Customer c = new Customer(UUID.randomUUID(), name, type, docNum, phone, null, null, true, false, "TEST");
        org.springframework.test.util.ReflectionTestUtils.setField(c, "createdAt", createdAt);
        return customerRepository.saveAndFlush(c);
    }
}
