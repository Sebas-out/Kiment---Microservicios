package com.kiments.salescustomers.reports;

import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.DocumentType;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.payments.domain.PaymentMethod;
import com.kiments.salescustomers.payments.domain.PaymentMethodKind;
import com.kiments.salescustomers.reports.service.SalesExcelExportService;
import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.security.BranchSecurityService;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SalesExcelExportServiceTest {

    @Mock private SaleRepository saleRepository;
    @Mock private BranchSecurityService securityService;

    private SalesExcelExportService excelService;

    @BeforeEach
    void setUp() {
        excelService = new SalesExcelExportService(saleRepository, securityService);
    }

    @Test
    @DisplayName("Sin fechas usa exclusivamente Hoy en America/Lima y rechaza rango invertido")
    void testDefaultDateRangeIsTodayLimaAndRejectsInvertedRange() {
        LocalDate todayLima = LocalDate.now(SalesExcelExportService.LIMA_ZONE);
        SalesExcelExportService.ExportDateRange defaultRange = excelService.resolveExportDateRange(null, null);

        assertEquals(todayLima, defaultRange.startDate());
        assertEquals(todayLima, defaultRange.endDate());
        assertEquals(todayLima.atStartOfDay(SalesExcelExportService.LIMA_ZONE).toInstant(), defaultRange.fromInstant());

        ApiException ex = assertThrows(ApiException.class,
                () -> excelService.resolveExportDateRange(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 1)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("INVALID_DATE_RANGE", ex.getErrorCode());
    }

    @Test
    @DisplayName("Exporta hojas Detalle Ventas e Items Venta con orderSequence, totales excluyendo DRAFT/CANCELLED, filtros, freeze y anti-fórmula")
    void testExportWorkbookStructureTotalsAndExclusions() throws Exception {
        UUID branchId = UUID.randomUUID();
        when(securityService.resolveBranchScope(branchId)).thenReturn(branchId);

        Customer c1 = new Customer(UUID.randomUUID(), "=HYPERLINK(\"evil\")", DocumentType.DNI, "12345678", "940111222", null, null, true, false, "SYS");
        PaymentMethod yape = new PaymentMethod(UUID.randomUUID(), "YAPE", "Yape", null, PaymentMethodKind.DIGITAL_WALLET, true);

        // 1. Venta CONFIRMADA (orderSequence = 101, total = 90.00)
        Sale confirmed = new Sale(
                UUID.randomUUID(), "ORD-1", 101L, SaleDocumentType.NOTA_DE_VENTA, branchId, "Tienda Centro",
                UUID.randomUUID(), "María Quispe", c1, c1.getName(), "DNI", "12345678",
                null, "940111222", null, new BigDecimal("100.00"), DiscountType.FIXED,
                new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("90.00"), null, null
        );
        confirmed.setSeriesCode("NV01");
        confirmed.setDocumentNumber("NV01-00000010");
        confirmed.setCommercialStatus(CommercialStatus.CONFIRMED);
        confirmed.getItems().add(new SaleItem(
                UUID.randomUUID(), confirmed, 1, UUID.randomUUID(), UUID.randomUUID(),
                "Polo Clásico", "SKU-1", "Negro", "M", 2, PriceType.REGULAR,
                new BigDecimal("50.00"), new BigDecimal("100.00"), new BigDecimal("10.00"), new BigDecimal("90.00")
        ));
        confirmed.getPayments().add(new SalePayment(
                UUID.randomUUID(), confirmed, yape, "YAPE", "Yape", "DIGITAL_WALLET",
                null, new BigDecimal("90.00"), null, null, "OP-991", null, null
        ));

        // 2. Venta ANULADA (orderSequence = 102, total = 60.00 -> excluida del total vendido)
        Sale cancelled = new Sale(
                UUID.randomUUID(), "ORD-2", 102L, SaleDocumentType.NOTA_DE_VENTA, branchId, "Tienda Centro",
                UUID.randomUUID(), "María Quispe", c1, "Cliente Dos", "SIN_DOCUMENTO", null,
                null, null, null, new BigDecimal("60.00"), DiscountType.NONE,
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("60.00"), null, null
        );
        cancelled.setSeriesCode("NV01");
        cancelled.setDocumentNumber("NV01-00000011");
        cancelled.setCommercialStatus(CommercialStatus.CANCELLED);
        cancelled.setCancelReason("Error de cajero");
        cancelled.getItems().add(new SaleItem(
                UUID.randomUUID(), cancelled, 1, UUID.randomUUID(), UUID.randomUUID(),
                "Gorra", "SKU-2", "Rojo", "U", 1, PriceType.REGULAR,
                new BigDecimal("60.00"), new BigDecimal("60.00"), BigDecimal.ZERO, new BigDecimal("60.00")
        ));

        // 3. Venta BORRADOR (orderSequence = 103, total = 40.00 -> excluida del total vendido)
        Sale draft = new Sale(
                UUID.randomUUID(), "ORD-3", 103L, SaleDocumentType.NOTA_DE_VENTA, branchId, "Tienda Centro",
                UUID.randomUUID(), "María Quispe", c1, "Cliente Tres", "SIN_DOCUMENTO", null,
                null, null, null, new BigDecimal("40.00"), DiscountType.NONE,
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("40.00"), null, null
        );
        draft.setCommercialStatus(CommercialStatus.DRAFT);
        draft.getItems().add(new SaleItem(
                UUID.randomUUID(), draft, 1, UUID.randomUUID(), UUID.randomUUID(),
                "Media", "SKU-3", "Blanco", "U", 2, PriceType.WHOLESALE,
                new BigDecimal("20.00"), new BigDecimal("40.00"), BigDecimal.ZERO, new BigDecimal("40.00")
        ));

        when(saleRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(confirmed, cancelled, draft));

        byte[] bytes = excelService.exportSalesExcel(branchId, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1));
        assertNotNull(bytes);
        assertTrue(bytes.length > 0);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertEquals(2, wb.getNumberOfSheets());
            XSSFSheet detailSheet = wb.getSheet("Detalle Ventas");
            XSSFSheet itemsSheet = wb.getSheet("Items Venta");
            assertNotNull(detailSheet);
            assertNotNull(itemsSheet);

            // Primera fila congelada y autofiltro activo en ambas hojas
            assertEquals(5, detailSheet.getPaneInformation().getHorizontalSplitPosition());
            assertEquals(5, itemsSheet.getPaneInformation().getHorizontalSplitPosition());
            assertTrue(detailSheet.getCTWorksheet().isSetAutoFilter());
            assertTrue(itemsSheet.getCTWorksheet().isSetAutoFilter());
            assertEquals("A5:P8", detailSheet.getCTWorksheet().getAutoFilter().getRef());
            assertEquals(11 * 256, detailSheet.getColumnWidth(0));
            assertEquals("Ref. Orden", detailSheet.getRow(4).getCell(15).getStringCellValue());
            assertTrue(detailSheet.getPrintSetup().getLandscape());
            assertFalse(detailSheet.isDisplayGridlines());
            assertTrue(detailSheet.getRow(2).getCell(0).getStringCellValue().contains("01/12/2026"));
            assertEquals("\"#\"0", detailSheet.getRow(5).getCell(0).getCellStyle().getDataFormatString());
            String preview = System.getProperty("excel.preview.path");
            if (preview != null) java.nio.file.Files.write(java.nio.file.Path.of(preview), bytes);

            // Fila 1 de Detalle Ventas: Pedido = 101, anti-fórmula en cliente, pago Yape, total = 90.0
            Row row1 = detailSheet.getRow(5);
            assertEquals(101.0, row1.getCell(0).getNumericCellValue());
            assertEquals("ORD-1", row1.getCell(15).getStringCellValue());
            assertEquals("Nota de Venta", row1.getCell(2).getStringCellValue());
            assertEquals("NV01-00000010", row1.getCell(3).getStringCellValue());
            assertEquals("Confirmada", row1.getCell(4).getStringCellValue());
            assertEquals("'=HYPERLINK(\"evil\")", row1.getCell(5).getStringCellValue());
            assertTrue(row1.getCell(10).getStringCellValue().contains("Yape: S/ 90.00 (OP-991)"));
            assertEquals(90.0, row1.getCell(13).getNumericCellValue());

            // Filas de totales en Detalle Ventas: Total vendido = 90.00 (excluye 60.00 anulada y 40.00 borrador)
            Row totalSoldRow = detailSheet.getRow(9);
            assertTrue(totalSoldRow.getCell(0).getStringCellValue().startsWith("TOTAL VENDIDO (Confirmadas)"));
            assertEquals(2.0, totalSoldRow.getCell(9).getNumericCellValue());
            assertEquals(100.0, totalSoldRow.getCell(11).getNumericCellValue());
            assertEquals(10.0, totalSoldRow.getCell(12).getNumericCellValue());
            assertEquals(90.0, totalSoldRow.getCell(13).getNumericCellValue());

            Row cancelledTotalRow = detailSheet.getRow(10);
            assertTrue(cancelledTotalRow.getCell(0).getStringCellValue().startsWith("Total Anuladas"));
            assertEquals(60.0, cancelledTotalRow.getCell(13).getNumericCellValue());

            Row draftTotalRow = detailSheet.getRow(11);
            assertTrue(draftTotalRow.getCell(0).getStringCellValue().startsWith("Total Borradores"));
            assertEquals(40.0, draftTotalRow.getCell(13).getNumericCellValue());

            // En Items Venta: Pedido = 101 en primera línea y totales separados por estado
            Row itemRow1 = itemsSheet.getRow(5);
            assertEquals(101.0, itemRow1.getCell(0).getNumericCellValue());
            assertEquals("Nota de Venta NV01-00000010", itemRow1.getCell(1).getStringCellValue());
            assertEquals("Confirmada", itemRow1.getCell(3).getStringCellValue());
            assertEquals(90.0, itemRow1.getCell(13).getNumericCellValue());

            Row itemsTotalSold = itemsSheet.getRow(9);
            assertTrue(itemsTotalSold.getCell(0).getStringCellValue().startsWith("TOTAL VENDIDO"));
            assertEquals(2.0, itemsTotalSold.getCell(10).getNumericCellValue());
            assertEquals(90.0, itemsTotalSold.getCell(13).getNumericCellValue());
        }
    }

    @Test
    @DisplayName("Propaga rechazo de autorización de sucursal")
    void testEnforcesBranchAuthorization() {
        UUID otherBranch = UUID.randomUUID();
        when(securityService.resolveBranchScope(otherBranch))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "BRANCH_ACCESS_DENIED", "Denegado"));

        ApiException ex = assertThrows(ApiException.class,
                () -> excelService.exportSalesExcel(otherBranch, null, null));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        verifyNoInteractions(saleRepository);
    }
}
