package com.kiments.billing.sunat;

import com.kiments.billing.company.Company;
import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.invoice.*;
import com.kiments.billing.series.FiscalDocumentType;
import com.kiments.billing.series.FiscalSeries;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.client.SunatGatewayPort;
import com.kiments.billing.sunat.client.SunatSoapGatewayAdapter;
import com.kiments.billing.sunat.config.BoletaDispatchMode;
import com.kiments.billing.sunat.config.CertificateValidator;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatEnvironment;
import com.kiments.billing.sunat.xml.*;
import com.kiments.billing.support.TestJwtAndCertHelper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Prueba opt-in real contra SUNAT BETA (volumen mínimo, sin estrés, datos ficticios).
 * Nunca apunta a PRODUCCION. Activar con: $env:RUN_SUNAT_BETA_TESTS="true"
 */
@EnabledIfEnvironmentVariable(named = "RUN_SUNAT_BETA_TESTS", matches = "true")
class BetaSunatOptInTest {

    private static final String BETA_URL = "https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService";
    private static final String BETA_RUC = "20000000001";
    private static final Path EVIDENCE_DIR = Path.of("target", "beta-evidence");

    @TempDir
    Path tempDir;

    @BeforeAll
    static void guardBetaOnlyAndPrepareEvidenceDir() throws Exception {
        assertTrue(BETA_URL.contains("e-beta.sunat.gob.pe") && !BETA_URL.contains("e-factura.sunat.gob.pe"),
                "Seguridad: BetaSunatOptInTest solo puede invocar a e-beta.sunat.gob.pe");
        Files.createDirectories(EVIDENCE_DIR);
    }

    @Test
    void sendsFacturaBoletaAndDailySummaryToOfficialSunatBeta() throws Exception {
        var pfx = TestJwtAndCertHelper.generateTestPfx(tempDir, BETA_RUC, "BetaTest123!");
        var certValidator = new CertificateValidator();
        var validated = certValidator.validateAndLoad(pfx.pfxBytes(), pfx.password(), BETA_RUC);

        Company company = new Company(
                UUID.randomUUID(), BETA_RUC, "EMPRESA DE DEMOSTRACION S.A.C.", "KIMENTS DEMO", "KIMENTS DEMO",
                "beta@example.invalid", "999888777", "Av. Prueba 123, Lima",
                "15", "1501", "150101", "150101", "0000", true, "beta-test"
        );

        UblInvoiceBuilder invoiceBuilder = new UblInvoiceBuilder();
        UblSummaryBuilder summaryBuilder = new UblSummaryBuilder();
        XmlDigitalSigner signer = new XmlDigitalSigner();
        XmlSchemaValidator schemaValidator = new XmlSchemaValidator();
        ZipPackageService zipService = new ZipPackageService();
        CdrParser cdrParser = new CdrParser();
        SunatSoapGatewayAdapter soap = createSoapAdapter(zipService, cdrParser);

        StringBuilder summaryLog = new StringBuilder();
        summaryLog.append("SUNAT BETA OPT-IN EVIDENCE - ").append(Instant.now()).append("\n");
        summaryLog.append("Endpoint: ").append(BETA_URL).append("\n\n");

        assertTrue(soap.checkWsdlReachability(BETA_URL), "WSDL de SUNAT BETA debe ser alcanzable");

        // 1. FACTURA (01) CONTADO -> sendBill
        Invoice factura = buildSampleInvoice(company, InvoiceType.FACTURA, "F001", 1L,
                CustomerDocType.RUC, "20100066603", "CLIENTE DEMO S.A.C.", "Av. Republica de Panama 100");
        byte[] unsignedFac = invoiceBuilder.buildUnsignedInvoiceXml(factura);
        var signedFac = signer.sign(unsignedFac, validated.privateKey(), validated.certificate());
        assertTrue(signer.verify(signedFac.signedXmlBytes(), validated.certificate().getPublicKey()));
        schemaValidator.validateInvoiceSunatRules(factura, signedFac.signedXmlBytes(), true);

        String facBase = BETA_RUC + "-01-F001-00000001";
        byte[] facZip = zipService.packSingleXml(facBase + ".xml", signedFac.signedXmlBytes());
        SunatDispatchResult facRes = soap.sendBill(new SunatGatewayPort.DispatchRequest(
                facBase + ".zip", facZip, BETA_URL, BETA_RUC, "MODDATOS", "MODDATOS"));
        assertInstanceOf(SunatDispatchResult.Accepted.class, facRes,
                () -> "Factura 01 no fue aceptada por BETA: " + facRes);
        var facAcc = (SunatDispatchResult.Accepted) facRes;
        Files.write(EVIDENCE_DIR.resolve(facBase + "-signed.xml"), signedFac.signedXmlBytes());
        Files.write(EVIDENCE_DIR.resolve("R-" + facBase + ".xml"), facAcc.cdrXmlBytes());
        summaryLog.append("1) FACTURA 01 sendBill -> code=").append(facAcc.responseCode())
                .append(" desc=").append(facAcc.description())
                .append(" notes=").append(facAcc.notes()).append("\n");

        Thread.sleep(1500);

        // 2. BOLETA INDIVIDUAL (03) -> sendBill
        Invoice boleta = buildSampleInvoice(company, InvoiceType.BOLETA, "B001", 1L,
                CustomerDocType.DNI, "12345678", "JUAN PEREZ DEMO", null);
        byte[] unsignedBol = invoiceBuilder.buildUnsignedInvoiceXml(boleta);
        var signedBol = signer.sign(unsignedBol, validated.privateKey(), validated.certificate());
        assertTrue(signer.verify(signedBol.signedXmlBytes(), validated.certificate().getPublicKey()));
        schemaValidator.validateInvoiceSunatRules(boleta, signedBol.signedXmlBytes(), true);

        String bolBase = BETA_RUC + "-03-B001-00000001";
        byte[] bolZip = zipService.packSingleXml(bolBase + ".xml", signedBol.signedXmlBytes());
        SunatDispatchResult bolRes = soap.sendBill(new SunatGatewayPort.DispatchRequest(
                bolBase + ".zip", bolZip, BETA_URL, BETA_RUC, "MODDATOS", "MODDATOS"));
        assertInstanceOf(SunatDispatchResult.Accepted.class, bolRes,
                () -> "Boleta 03 individual no fue aceptada por BETA: " + bolRes);
        var bolAcc = (SunatDispatchResult.Accepted) bolRes;
        Files.write(EVIDENCE_DIR.resolve(bolBase + "-signed.xml"), signedBol.signedXmlBytes());
        Files.write(EVIDENCE_DIR.resolve("R-" + bolBase + ".xml"), bolAcc.cdrXmlBytes());
        summaryLog.append("2) BOLETA 03 sendBill -> code=").append(bolAcc.responseCode())
                .append(" desc=").append(bolAcc.description())
                .append(" notes=").append(bolAcc.notes()).append("\n");

        Thread.sleep(1500);

        // 3. RESUMEN DIARIO DE BOLETAS (RC) -> sendSummary + getStatus
        LocalDate today = LocalDate.now(InvoicePersistenceTxService.LIMA_ZONE);
        Invoice boletaResumen = buildSampleInvoice(company, InvoiceType.BOLETA, "B002", 1L,
                CustomerDocType.DNI, "87654321", "MARIA LOPEZ DEMO", null);
        String rcCode = "RC-" + today.format(DateTimeFormatter.BASIC_ISO_DATE) + "-00001";
        DailySummary summary = new DailySummary(
                UUID.randomUUID(), company, SunatEnvironment.BETA, IntegrationMode.REAL,
                rcCode, today, today, 1, "beta-test");
        summary.getItems().add(new DailySummaryItem(UUID.randomUUID(), summary, boletaResumen, 1, "1"));

        byte[] unsignedRc = summaryBuilder.buildUnsignedSummaryXml(summary);
        var signedRc = signer.sign(unsignedRc, validated.privateKey(), validated.certificate());
        assertTrue(signer.verify(signedRc.signedXmlBytes(), validated.certificate().getPublicKey()));
        schemaValidator.validateSummaryOrVoidStructure(
                signedRc.signedXmlBytes(),
                "SummaryDocuments",
                "urn:sunat:names:specification:ubl:peru:schema:xsd:SummaryDocuments-1",
                rcCode,
                true
        );

        String rcBase = BETA_RUC + "-" + rcCode;
        byte[] rcZip = zipService.packSingleXml(rcBase + ".xml", signedRc.signedXmlBytes());
        SunatDispatchResult rcSendRes = soap.sendSummary(new SunatGatewayPort.DispatchRequest(
                rcBase + ".zip", rcZip, BETA_URL, BETA_RUC, "MODDATOS", "MODDATOS"));
        assertInstanceOf(SunatDispatchResult.TicketReceived.class, rcSendRes,
                () -> "Resumen Diario sendSummary no devolvió ticket en BETA: " + rcSendRes);
        String ticket = ((SunatDispatchResult.TicketReceived) rcSendRes).ticket();
        assertNotNull(ticket);
        Files.write(EVIDENCE_DIR.resolve(rcBase + "-signed.xml"), signedRc.signedXmlBytes());

        SunatDispatchResult rcPollRes = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            Thread.sleep(2000);
            rcPollRes = soap.getStatus(ticket, BETA_URL, BETA_RUC, "MODDATOS", "MODDATOS");
            if (!(rcPollRes instanceof SunatDispatchResult.TicketInProcess)) {
                break;
            }
        }
        summaryLog.append("3) RESUMEN DIARIO ").append(rcCode).append(" sendSummary -> ticket=").append(ticket)
                .append(" | getStatus -> ").append(rcPollRes).append("\n");
        if (rcPollRes instanceof SunatDispatchResult.Accepted rcAcc && rcAcc.cdrXmlBytes() != null) {
            Files.write(EVIDENCE_DIR.resolve("R-" + rcBase + ".xml"), rcAcc.cdrXmlBytes());
            summaryLog.append("   CDR RC code=").append(rcAcc.responseCode()).append(" desc=").append(rcAcc.description()).append("\n");
        }
        Files.writeString(EVIDENCE_DIR.resolve("beta-evidence-summary.txt"), summaryLog.toString(), StandardCharsets.UTF_8);

        final SunatDispatchResult finalRcPollRes = rcPollRes;
        assertFalse(finalRcPollRes instanceof SunatDispatchResult.Rejected,
                () -> "Resumen Diario fue rechazado por BETA: " + finalRcPollRes);
        assertTrue(finalRcPollRes instanceof SunatDispatchResult.Accepted
                        || finalRcPollRes instanceof SunatDispatchResult.TicketInProcess
                        || finalRcPollRes instanceof SunatDispatchResult.UncertainTransport,
                () -> "Resultado inesperado en getStatus BETA: " + finalRcPollRes);
    }

    private SunatSoapGatewayAdapter createSoapAdapter(ZipPackageService zipService, CdrParser cdrParser) {
        BillingProperties props = new BillingProperties(
                null, null, null, null,
                new BillingProperties.Sunat(false,
                        BETA_URL,
                        "https://e-factura.sunat.gob.pe/ol-ti-itcpfegem/billService",
                        "https://e-factura.sunat.gob.pe/ol-it-wsconscpegem/billConsultService",
                        10000, 30000, new BigDecimal("700.00"), 7, 7),
                null, "http://localhost:3000"
        );
        return new SunatSoapGatewayAdapter(props, zipService, cdrParser);
    }

    private Invoice buildSampleInvoice(Company company, InvoiceType type, String seriesCode, long corr,
                                       CustomerDocType custType, String custNum, String custName, String custAddr) {
        FiscalSeries series = new FiscalSeries(
                UUID.randomUUID(), company, SunatEnvironment.BETA, type.getSeriesDocType(), seriesCode, 0, true, true);
        String fullNum = String.format("%s-%08d", seriesCode, corr);
        Invoice inv = new Invoice(
                UUID.randomUUID(), UUID.randomUUID(), null, UUID.randomUUID(), company,
                BETA_RUC, company.getBusinessName(), company.getTradeName(), "0000",
                company.getFiscalAddress(), company.getUbigeo(), SunatEnvironment.BETA,
                IntegrationMode.REAL,
                type == InvoiceType.FACTURA ? BoletaDispatchMode.INDIVIDUAL : BoletaDispatchMode.INDIVIDUAL,
                type, series, corr, fullNum,
                LocalDate.now(InvoicePersistenceTxService.LIMA_ZONE),
                LocalTime.now(InvoicePersistenceTxService.LIMA_ZONE).withNano(0),
                "PEN", "0101", PaymentCondition.CONTADO, null,
                custType, custNum, custName, custAddr, null,
                new BigDecimal("18.00"), new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("18.00"), new BigDecimal("118.00"),
                "SON CIENTO DIECIOCHO CON 00/100 SOLES", "beta-test"
        );
        inv.getLines().add(new InvoiceLine(
                UUID.randomUUID(), inv, 1, UUID.randomUUID(), UUID.randomUUID(),
                "DEMO-01", "Producto de prueba BETA", "NIU", BigDecimal.ONE,
                "10", new BigDecimal("118.0000"), new BigDecimal("100.000000"),
                new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("18.00"), new BigDecimal("118.00")
        ));
        return inv;
    }
}
