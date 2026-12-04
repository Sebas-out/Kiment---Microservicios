package com.kiments.salescustomers.numbering;

import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.numbering.domain.DocumentSeries;
import com.kiments.salescustomers.numbering.domain.SeriesDocumentType;
import com.kiments.salescustomers.numbering.dto.NumberingDtos;
import com.kiments.salescustomers.numbering.repository.DocumentSeriesRepository;
import com.kiments.salescustomers.numbering.service.NumberingService;
import com.kiments.salescustomers.security.CurrentUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NumberingServiceTest {

    @Mock
    private DocumentSeriesRepository seriesRepository;

    @Mock
    private AuditService auditService;

    private NumberingService numberingService;
    private CurrentUser adminUser;

    @BeforeEach
    void setUp() {
        numberingService = new NumberingService(seriesRepository, auditService);
        adminUser = new CurrentUser(UUID.randomUUID(), "ADMIN", Set.of(), null, null);
    }

    @Test
    @DisplayName("Debe rechazar la creación de series fiscales que pertenecen a Facturación")
    void testRejectFiscalSeriesCreation() {
        NumberingDtos.CreateSeries reqBoleta = new NumberingDtos.CreateSeries("BOLETA", "B001", 0L, true);
        ApiException ex1 = assertThrows(ApiException.class, () -> numberingService.create(reqBoleta, adminUser));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex1.getStatus());
        assertEquals("FISCAL_SERIES_NOT_MANAGED", ex1.getErrorCode());

        NumberingDtos.CreateSeries reqFactura = new NumberingDtos.CreateSeries("FACTURA", "F001", 0L, true);
        ApiException ex2 = assertThrows(ApiException.class, () -> numberingService.create(reqFactura, adminUser));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex2.getStatus());
        assertEquals("FISCAL_SERIES_NOT_MANAGED", ex2.getErrorCode());
    }

    @Test
    @DisplayName("Debe permitir crear series comerciales internas (NOTA_DE_VENTA, COTIZACION)")
    void testCreateCommercialSeriesSuccess() {
        NumberingDtos.CreateSeries reqNota = new NumberingDtos.CreateSeries("NOTA_DE_VENTA", "NV02", 0L, true);
        when(seriesRepository.existsByDocumentTypeAndSeriesCode(SeriesDocumentType.NOTA_DE_VENTA, "NV02")).thenReturn(false);

        DocumentSeries saved = new DocumentSeries(UUID.randomUUID(), SeriesDocumentType.NOTA_DE_VENTA, "NV02", 0L, true);
        when(seriesRepository.save(any(DocumentSeries.class))).thenReturn(saved);

        NumberingDtos.SeriesResponse res = numberingService.create(reqNota, adminUser);
        assertNotNull(res);
        assertEquals("NV02", res.seriesCode());
        assertEquals(0L, res.lastNumber());
        assertEquals(1L, res.nextNumber());
        assertEquals("MS-03 Sales & Customers", res.ownerService());
    }

    @Test
    @DisplayName("No debe permitir cambiar código de serie si ya fue utilizada")
    void testCannotChangeSeriesCodeWhenUsed() {
        UUID seriesId = UUID.randomUUID();
        DocumentSeries series = new DocumentSeries(seriesId, SeriesDocumentType.NOTA_DE_VENTA, "NV01", 15L, true);
        when(seriesRepository.findByIdWithLock(seriesId)).thenReturn(Optional.of(series));

        NumberingDtos.UpdateSeries updateReq = new NumberingDtos.UpdateSeries("NV99", null, null);

        ApiException ex = assertThrows(ApiException.class, () -> numberingService.update(seriesId, updateReq, adminUser));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertEquals("SERIES_CODE_IMMUTABLE_ONCE_USED", ex.getErrorCode());
    }

    @Test
    @DisplayName("No debe permitir retroceder el correlativo actual")
    void testCannotDecreaseCorrelative() {
        UUID seriesId = UUID.randomUUID();
        DocumentSeries series = new DocumentSeries(seriesId, SeriesDocumentType.NOTA_DE_VENTA, "NV01", 50L, true);
        when(seriesRepository.findByIdWithLock(seriesId)).thenReturn(Optional.of(series));

        NumberingDtos.UpdateSeries updateReq = new NumberingDtos.UpdateSeries(null, 40L, null);

        ApiException ex = assertThrows(ApiException.class, () -> numberingService.update(seriesId, updateReq, adminUser));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("CORRELATIVE_CANNOT_DECREASE", ex.getErrorCode());
    }

    @Test
    @DisplayName("Debe generar número correlativo atómicamente con formato serie-8dígitos")
    void testAtomicCorrelativeGeneration() {
        DocumentSeries series = new DocumentSeries(UUID.randomUUID(), SeriesDocumentType.NOTA_DE_VENTA, "NV01", 123L, true);
        when(seriesRepository.findBySeriesCodeWithLock(SeriesDocumentType.NOTA_DE_VENTA, "NV01")).thenReturn(Optional.of(series));
        when(seriesRepository.save(any(DocumentSeries.class))).thenReturn(series);

        var result = numberingService.nextCorrelative(SeriesDocumentType.NOTA_DE_VENTA, "NV01");

        assertEquals("NV01", result.seriesCode());
        assertEquals(124L, result.sequenceNumber());
        assertEquals("NV01-00000124", result.fullDocumentNumber());
    }
}
