package com.kiments.billing.sunat;

import com.kiments.billing.company.Company;
import com.kiments.billing.invoice.*;
import com.kiments.billing.series.FiscalDocumentType;
import com.kiments.billing.series.FiscalSeries;
import com.kiments.billing.sunat.config.BoletaDispatchMode;
import com.kiments.billing.sunat.config.CertificateValidator;
import com.kiments.billing.sunat.config.IntegrationMode;
import com.kiments.billing.sunat.config.SunatEnvironment;
import com.kiments.billing.sunat.xml.*;
import com.kiments.billing.support.TestJwtAndCertHelper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class UblAndSignatureTest {

    @TempDir
    Path tempDir;

    private final UblInvoiceBuilder invoiceBuilder = new UblInvoiceBuilder();
    private final UblSummaryBuilder summaryBuilder = new UblSummaryBuilder();
    private final UblVoidBuilder voidBuilder = new UblVoidBuilder();
    private final XmlDigitalSigner signer = new XmlDigitalSigner();
    private final CertificateValidator certValidator = new CertificateValidator();
    private final QrCodeService qrService = new QrCodeService();

    @Test
    void buildsAndSignsFacturaUbl21AndVerifiesCryptographically() throws Exception {
        Company company = new Company(
                UUID.randomUUID(), "20601234567", "KIMENTS PERU S.A.C.", "KIMENTS", "KIMENTS",
                "facturacion@kiments.pe", "999888777", "Av. Prueba 123, Lima",
                "15", "1501", "150101", "150101", "0000", true, "admin"
        );
        FiscalSeries series = new FiscalSeries(
                UUID.randomUUID(), company, SunatEnvironment.BETA, FiscalDocumentType.FACTURA, "F001", 1, true, true);

        Invoice inv = new Invoice(
                UUID.randomUUID(), UUID.randomUUID(), null, UUID.randomUUID(), company,
                company.getRuc(), company.getBusinessName(), company.getTradeName(), "0000",
                company.getFiscalAddress(), company.getUbigeo(), SunatEnvironment.BETA,
                IntegrationMode.REAL, BoletaDispatchMode.INDIVIDUAL, InvoiceType.FACTURA,
                series, 1L, "F001-00000001", LocalDate.of(2026, 12, 1), LocalTime.of(14, 30, 0),
                "PEN", "0101", PaymentCondition.CREDITO, new BigDecimal("118.00"),
                CustomerDocType.RUC, "20100066603", "CLIENTE EMPRESA S.A.C.",
                "Av. Cliente 456, San Isidro", "cliente@empresa.pe",
                new BigDecimal("18.00"), new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("18.00"), new BigDecimal("118.00"),
                "SON CIENTO DIECIOCHO CON 00/100 SOLES", "user-1"
        );
        inv.getLines().add(new InvoiceLine(
                UUID.randomUUID(), inv, 1, UUID.randomUUID(), UUID.randomUUID(),
                "POLO-NEG-M", "Polo Negro Talla M", "NIU", new BigDecimal("1"),
                "10", new BigDecimal("118.0000"), new BigDecimal("100.000000"),
                new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("18.00"), new BigDecimal("118.00")
        ));
        inv.getInstallments().add(new InvoiceInstallment(
                UUID.randomUUID(), inv, 1, new BigDecimal("118.00"), LocalDate.of(2026, 12, 31)
        ));

        byte[] unsigned = invoiceBuilder.buildUnsignedInvoiceXml(inv);
        var pfx = TestJwtAndCertHelper.generateTestPfx(tempDir, "20601234567", "TestPass123!");
        var validated = certValidator.validateAndLoad(pfx.pfxBytes(), pfx.password(), "20601234567");

        var signed = signer.sign(unsigned, validated.privateKey(), validated.certificate());
        assertNotNull(signed.digestValue());
        assertNotNull(signed.signatureValue());
        assertTrue(signer.verify(signed.signedXmlBytes(), validated.certificate().getPublicKey()));

        // Alterar un monto en el XML debe invalidar la firma XMLDSig
        String tampered = new String(signed.signedXmlBytes(), StandardCharsets.UTF_8)
                .replace("118.00", "999.00");
        assertFalse(signer.verify(tampered.getBytes(StandardCharsets.UTF_8), validated.certificate().getPublicKey()));

        // Verificar nodos clave UBL 2.1
        Document doc = SecureXmlHelper.newSecureDocumentBuilderFactory()
                .newDocumentBuilder()
                .parse(new ByteArrayInputStream(signed.signedXmlBytes()));
        assertEquals("Invoice", doc.getDocumentElement().getLocalName());
        assertTrue(new String(signed.signedXmlBytes(), StandardCharsets.UTF_8).contains("<cbc:PaymentMeansID>Cuota001</cbc:PaymentMeansID>"));

        inv.setXmlDigestValue(signed.digestValue());
        inv.setXmlSignatureValue(signed.signatureValue());
        String qr = qrService.buildQrPayload(inv);
        assertTrue(qr.startsWith("20601234567|01|F001|1|18.00|118.00|2026-12-01|6|20100066603|"));
        byte[] qrPng = qrService.renderQrPng(qr, 150);
        assertTrue(qrPng.length > 100);
    }

    @Test
    void buildsAndSignsSummaryAndVoidXmls() throws Exception {
        Company company = new Company(
                UUID.randomUUID(), "20601234567", "KIMENTS PERU S.A.C.", "KIMENTS", "KIMENTS",
                "facturacion@kiments.pe", "999888777", "Av. Prueba 123, Lima",
                "15", "1501", "150101", "150101", "0000", true, "admin"
        );
        FiscalSeries bSeries = new FiscalSeries(
                UUID.randomUUID(), company, SunatEnvironment.BETA, FiscalDocumentType.BOLETA, "B001", 1, true, true);
        Invoice boleta = new Invoice(
                UUID.randomUUID(), UUID.randomUUID(), null, UUID.randomUUID(), company,
                company.getRuc(), company.getBusinessName(), company.getTradeName(), "0000",
                company.getFiscalAddress(), company.getUbigeo(), SunatEnvironment.BETA,
                IntegrationMode.REAL, BoletaDispatchMode.RESUMEN_DIARIO, InvoiceType.BOLETA,
                bSeries, 1L, "B001-00000001", LocalDate.of(2026, 12, 1), LocalTime.of(10, 0, 0),
                "PEN", "0101", PaymentCondition.CONTADO, null,
                CustomerDocType.DNI, "12345678", "JUAN PEREZ", null, null,
                new BigDecimal("18.00"), new BigDecimal("50.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("9.00"), new BigDecimal("59.00"),
                "SON CINCUENTA Y NUEVE CON 00/100 SOLES", "user-1"
        );

        DailySummary summary = new DailySummary(
                UUID.randomUUID(), company, SunatEnvironment.BETA, IntegrationMode.REAL,
                "RC-20261201-00001", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), 1, "user-1"
        );
        summary.getItems().add(new DailySummaryItem(UUID.randomUUID(), summary, boleta, 1, "1"));

        var pfx = TestJwtAndCertHelper.generateTestPfx(tempDir, "20601234567", "TestPass123!");
        var validated = certValidator.validateAndLoad(pfx.pfxBytes(), pfx.password(), "20601234567");

        byte[] signedSummary = signer.sign(summaryBuilder.buildUnsignedSummaryXml(summary),
                validated.privateKey(), validated.certificate()).signedXmlBytes();
        assertTrue(signer.verify(signedSummary, validated.certificate().getPublicKey()));
        String summaryStr = new String(signedSummary, StandardCharsets.UTF_8);
        assertTrue(summaryStr.contains("<cbc:ID>B001-00000001</cbc:ID>"));
        assertTrue(summaryStr.contains("<cbc:Percent>18.00</cbc:Percent>"));

        XmlSchemaValidator schemaValidator = new XmlSchemaValidator();
        schemaValidator.validateSummaryOrVoidStructure(
                signedSummary,
                "SummaryDocuments",
                "urn:sunat:names:specification:ubl:peru:schema:xsd:SummaryDocuments-1",
                "RC-20261201-00001",
                true
        );

        VoidCommunication vc = new VoidCommunication(
                UUID.randomUUID(), company, SunatEnvironment.BETA, IntegrationMode.REAL,
                "RA-20261201-00001", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), 1,
                "Error en RUC receptor", "user-1"
        );
        vc.getItems().add(new VoidCommunicationItem(UUID.randomUUID(), vc, boleta, 1, "Error en RUC receptor"));
        byte[] signedVoid = signer.sign(voidBuilder.buildUnsignedVoidXml(vc),
                validated.privateKey(), validated.certificate()).signedXmlBytes();
        assertTrue(signer.verify(signedVoid, validated.certificate().getPublicKey()));
        assertTrue(new String(signedVoid, StandardCharsets.UTF_8).contains("<sac:VoidReasonDescription>"));
        schemaValidator.validateSummaryOrVoidStructure(
                signedVoid,
                "VoidedDocuments",
                "urn:sunat:names:specification:ubl:peru:schema:xsd:VoidedDocuments-1",
                "RA-20261201-00001",
                true
        );
    }

    @Test
    void validatesOfficialUbl21XsdAndRejectsMalformedOrExternalSchemaXml() throws Exception {
        Company company = new Company(
                UUID.randomUUID(), "20601234567", "KIMENTS PERU S.A.C.", "KIMENTS", "KIMENTS",
                "facturacion@kiments.pe", "999888777", "Av. Prueba 123, Lima",
                "15", "1501", "150101", "150101", "0000", true, "admin"
        );
        FiscalSeries series = new FiscalSeries(
                UUID.randomUUID(), company, SunatEnvironment.BETA, FiscalDocumentType.BOLETA, "B001", 1, true, true);
        Invoice boleta = new Invoice(
                UUID.randomUUID(), UUID.randomUUID(), null, UUID.randomUUID(), company,
                company.getRuc(), company.getBusinessName(), company.getTradeName(), "0000",
                company.getFiscalAddress(), company.getUbigeo(), SunatEnvironment.BETA,
                IntegrationMode.SIMULADO, BoletaDispatchMode.INDIVIDUAL, InvoiceType.BOLETA,
                series, 1L, "B001-00000001", LocalDate.of(2026, 12, 1), LocalTime.of(10, 0, 0),
                "PEN", "0101", PaymentCondition.CONTADO, null,
                CustomerDocType.DNI, "12345678", "JUAN PEREZ", null, null,
                new BigDecimal("18.00"), new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("18.00"), new BigDecimal("118.00"),
                "SON CIENTO DIECIOCHO CON 00/100 SOLES", "user-1"
        );
        boleta.getLines().add(new InvoiceLine(
                UUID.randomUUID(), boleta, 1, UUID.randomUUID(), UUID.randomUUID(),
                "SKU-B", "Producto Boleta", "NIU", BigDecimal.ONE,
                "10", new BigDecimal("118.0000"), new BigDecimal("100.000000"),
                new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("18.00"), new BigDecimal("118.00")
        ));

        XmlSchemaValidator validator = new XmlSchemaValidator();

        // XML simulado sin certificado omite UBLExtensions y cumple OASIS UBL-Invoice-2.1.xsd
        byte[] unsignedNoContainer = invoiceBuilder.buildUnsignedInvoiceXml(boleta, false);
        validator.validateInvoiceSunatRules(boleta, unsignedNoContainer, false);
        String xmlStr = new String(unsignedNoContainer, StandardCharsets.UTF_8);
        assertTrue(xmlStr.contains("schemeAgencyName=\"PE:INEI\""));

        // Un ext:ExtensionContent vacío viola el esquema oficial OASIS XSD y debe fallar
        byte[] invalidEmptyExt = invoiceBuilder.buildUnsignedInvoiceXml(boleta, true);
        var xsdEx = assertThrows(com.kiments.billing.common.ApiException.class,
                () -> validator.validateInvoiceXsd(invalidEmptyExt));
        assertEquals("XSD_VALIDATION_FAILED", xsdEx.getErrorCode());

        // Elemento desconocido debe ser rechazado por UBL-Invoice-2.1.xsd
        String invalidTag = xmlStr.replace("<cbc:UBLVersionID>2.1</cbc:UBLVersionID>",
                "<cbc:UBLVersionID>2.1</cbc:UBLVersionID><cbc:UnexpectedTag>BAD</cbc:UnexpectedTag>");
        assertThrows(com.kiments.billing.common.ApiException.class,
                () -> validator.validateInvoiceXsd(invalidTag.getBytes(StandardCharsets.UTF_8)));

        // Un ApplicationResponse UBL 2.1 conforme cumple UBL-ApplicationResponse-2.1.xsd
        String validAppResp = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ApplicationResponse xmlns="urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2"
                                     xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
                                     xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
                    <cbc:ID>123456</cbc:ID>
                    <cbc:IssueDate>2026-12-01</cbc:IssueDate>
                    <cac:SenderParty>
                        <cac:PartyIdentification><cbc:ID>20131312955</cbc:ID></cac:PartyIdentification>
                    </cac:SenderParty>
                    <cac:ReceiverParty>
                        <cac:PartyIdentification><cbc:ID>20601234567</cbc:ID></cac:PartyIdentification>
                    </cac:ReceiverParty>
                    <cac:DocumentResponse>
                        <cac:Response>
                            <cbc:ReferenceID>F001-00000001</cbc:ReferenceID>
                            <cbc:ResponseCode>0</cbc:ResponseCode>
                        </cac:Response>
                        <cac:DocumentReference>
                            <cbc:ID>F001-00000001</cbc:ID>
                        </cac:DocumentReference>
                    </cac:DocumentResponse>
                </ApplicationResponse>
                """;
        validator.validateApplicationResponseXsd(validAppResp.getBytes(StandardCharsets.UTF_8));
    }
}
