package com.kiments.billing.document;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.company.CompanyDtos;
import com.kiments.billing.company.CompanyService;
import com.kiments.billing.invoice.*;
import com.kiments.billing.security.CurrentUser;
import com.kiments.billing.series.FiscalSeriesDtos;
import com.kiments.billing.series.FiscalSeriesService;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.client.SunatGatewayPort;
import com.kiments.billing.sunat.config.*;
import com.kiments.billing.sunat.xml.ZipPackageService;
import com.kiments.billing.support.TestJwtAndCertHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class PdfAndVoidIntegrationTest {

    @TempDir
    Path tempDir;

    @Autowired CompanyService companyService;
    @Autowired SunatConfigService sunatConfigService;
    @Autowired FiscalSeriesService seriesService;
    @Autowired InvoiceEmissionService emissionService;
    @Autowired InvoiceQueryService queryService;
    @Autowired VoidCommunicationService voidService;
    @Autowired ZipPackageService zipService;

    @MockitoBean
    SunatGatewayPort sunatGateway;

    private static final UUID BRANCH_A = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1");
    private CurrentUser admin;

    @BeforeEach
    void setup() throws Exception {
        admin = new CurrentUser(UUID.randomUUID(), "ADMIN", Set.of("INVOICE_CREATE", "INVOICE_READ"), null, null, "Admin", false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        try {
            companyService.getPrimaryCompany();
        } catch (ApiException ex) {
            companyService.createPrimaryCompany(new CompanyDtos.CreateCompanyRequest(
                    "20601234567", "KIMENTS PERU S.A.C.", "KIMENTS", "KIMENTS",
                    "facturacion@kiments.pe", "999888777", "Av. Lima 100",
                    "15", "1501", "150101", "150101", "0000", true
            ), admin);
        }
        companyService.upsertBranchFiscalSetting(BRANCH_A,
                new CompanyDtos.UpsertBranchFiscalSettingRequest("0001", "Av. Tienda A 123", "150101", true), admin);

        var pfx = TestJwtAndCertHelper.generateTestPfx(tempDir, "20601234567", "CertPass2026!");
        sunatConfigService.uploadCertificate(
                new MockMultipartFile("file", "cert-test.pfx", "application/x-pkcs12", pfx.pfxBytes()),
                pfx.password(), admin);

        sunatConfigService.upsertConfig(new SunatConfigDtos.UpdateSunatConfigRequest(
                SunatEnvironment.BETA, IntegrationMode.REAL, true,
                "MODDATOS", "MODDATOS", false, new BigDecimal("18.00"),
                BoletaDispatchMode.INDIVIDUAL, null, null, null, null, false, null, null, null
        ), admin);

        if (seriesService.list(SunatEnvironment.BETA).stream().noneMatch(s -> s.seriesCode().equals("F002"))) {
            seriesService.create(new FiscalSeriesDtos.CreateFiscalSeriesRequest(
                    "FACTURA", SunatEnvironment.BETA, "F002", 0L, false, true), admin);
        }
    }

    @Test
    void generatesPdfA4AndTicket80AndVoidsAcceptedFactura() throws Exception {
        String cdrXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ApplicationResponse xmlns="urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2"
                                     xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
                                     xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
                    <cac:DocumentResponse><cac:Response><cbc:ResponseCode>0</cbc:ResponseCode><cbc:Description>OK</cbc:Description></cac:Response></cac:DocumentResponse>
                </ApplicationResponse>
                """;
        byte[] cdrZip = zipService.packSingleXml("R-F002.xml", cdrXml.getBytes(StandardCharsets.UTF_8));
        when(sunatGateway.sendBill(any())).thenReturn(new SunatDispatchResult.Accepted("0", "OK", List.of(), cdrZip, new byte[]{1}));
        when(sunatGateway.sendSummary(any())).thenReturn(new SunatDispatchResult.TicketReceived("88776655"));
        when(sunatGateway.getStatus(any(), any(), any(), any(), any())).thenReturn(
                new SunatDispatchResult.Accepted("0", "Baja aceptada", List.of(), cdrZip, new byte[]{1}));

        var req = new InvoiceDtos.EmitInvoiceRequest(
                UUID.randomUUID(), BRANCH_A, InvoiceType.FACTURA, "F002", "NV01-00000010", "PEN", "0101", true,
                PaymentCondition.CONTADO, null, null,
                new InvoiceDtos.EmitCustomerRequest(CustomerDocType.RUC, "20100066603", "CLIENTE DEMO S.A.C.", "Av. Demo 123", null),
                List.of(new InvoiceDtos.EmitItemRequest(
                        UUID.randomUUID(), UUID.randomUUID(), "SKU-PDF", "Casaca Jean", "NIU",
                        BigDecimal.ONE, new BigDecimal("236.00"), BigDecimal.ZERO, new BigDecimal("236.00"), "10"
                )),
                new BigDecimal("236.00"), false
        );

        var emitted = emissionService.emit(req, "idem-pdf-void-1", admin).response();
        assertEquals(InvoiceStatus.ACCEPTED, emitted.status());

        // Real PNG logo fixture: verify both printable formats embed the configured image.
        var image = new java.awt.image.BufferedImage(320, 100, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        graphics.setColor(java.awt.Color.WHITE); graphics.fillRect(0, 0, 320, 100);
        graphics.setColor(new java.awt.Color(25, 45, 80));
        graphics.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 34));
        graphics.drawString("KIMENTS DEMO", 20, 62); graphics.dispose();
        var logo = new java.io.ByteArrayOutputStream(); javax.imageio.ImageIO.write(image, "png", logo);
        var versionBefore = companyService.getPrimaryCompany().version();
        var uploaded = companyService.uploadLogo(new MockMultipartFile("file", "logo.png", "image/png", logo.toByteArray()), admin);
        assertTrue(uploaded.version() > versionBefore);
        // Verificar PDF A4, Ticket 80mm, XML y CDR
        var pdfA4 = queryService.getPdfA4(emitted.id());
        assertTrue(new String(pdfA4.bytes(), 0, 5, StandardCharsets.US_ASCII).equals("%PDF-"));
        var ticket = queryService.getTicket80(emitted.id());
        assertTrue(new String(ticket.bytes(), 0, 5, StandardCharsets.US_ASCII).equals("%PDF-"));
        assertLogo(pdfA4.bytes(), 320);
        assertLogo(ticket.bytes(), 320);
        var preview = java.nio.file.Path.of("target/branding-preview"); java.nio.file.Files.createDirectories(preview);
        java.nio.file.Files.write(preview.resolve("fiscal-a4.pdf"), pdfA4.bytes());
        java.nio.file.Files.write(preview.resolve("fiscal-ticket.pdf"), ticket.bytes());
        companyService.removeLogo(admin);
        assertFalse(companyService.getPrimaryCompany().hasLogo());
        assertLogo(queryService.getTicket80(emitted.id()).bytes(), -1);
        var xml = queryService.getXml(emitted.id());
        assertTrue(new String(xml.bytes(), StandardCharsets.UTF_8).contains("F002-00000001"));
        var cdr = queryService.getCdr(emitted.id());
        assertTrue(cdr.bytes().length > 10);

        // Verificar filtrado en BD antes de paginar
        var filtered = queryService.list(BRANCH_A, InvoiceType.FACTURA, InvoiceStatus.ACCEPTED,
                SunatEnvironment.BETA, emitted.saleId(), "F002", "CLIENTE DEMO", null, null, 0, 10);
        assertEquals(1, filtered.totalElements());

        // Comunicación de Baja (RA) sobre la Factura
        var voidResp = voidService.voidFactura(emitted.id(), "Error en dirección de entrega", admin);
        assertEquals(SummaryStatus.TICKET_RECEIVED, voidResp.status());
        assertEquals(InvoiceStatus.VOID_PENDING, queryService.getById(emitted.id()).status());

        var voidDone = voidService.pollVoidTicket(voidResp.id(), admin);
        assertEquals(SummaryStatus.ACCEPTED, voidDone.status());
        assertEquals(InvoiceStatus.VOIDED, queryService.getById(emitted.id()).status());
    }
    private void assertLogo(byte[] bytes, int expectedWidth) throws Exception {
        var reader = new com.lowagie.text.pdf.PdfReader(bytes);
        boolean logo = false;
        for (int i = 0; i < reader.getXrefSize(); i++) {
            var obj = reader.getPdfObject(i);
            if (obj instanceof com.lowagie.text.pdf.PdfDictionary dict
                    && com.lowagie.text.pdf.PdfName.IMAGE.equals(dict.getAsName(com.lowagie.text.pdf.PdfName.SUBTYPE))) {
                var width = dict.getAsNumber(com.lowagie.text.pdf.PdfName.WIDTH);
                if (width != null && width.intValue() == 320) logo = true;
            }
        }
        reader.close(); assertEquals(expectedWidth == 320, logo);
    }

}
