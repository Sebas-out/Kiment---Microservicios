package com.kiments.billing.sunat;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.MoneyCalculator;
import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.client.SunatSoapGatewayAdapter;
import com.kiments.billing.sunat.xml.CdrParser;
import com.kiments.billing.sunat.xml.ZipPackageService;
import com.kiments.billing.config.BillingProperties;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class SunatSoapAndCdrParsingTest {

    private final ZipPackageService zipService = new ZipPackageService();
    private final CdrParser cdrParser = new CdrParser();
    private final BillingProperties props = new BillingProperties(
            new BillingProperties.Auth("http://localhost:8080", "kiments-api", "http://localhost:8080/api/v1/auth/me", false, 3000, 5000),
            new BillingProperties.Ms03("http://localhost:8083", false, "svc", 3000, 5000),
            new BillingProperties.Crypto("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=", "v1"),
            new BillingProperties.Storage("target/test-storage", 1572864, 5242880),
            new BillingProperties.Sunat(false, "https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService",
                    "https://e-factura.sunat.gob.pe/ol-ti-itcpfegem/billService",
                    "https://e-factura.sunat.gob.pe/ol-it-wsconscpegem/billConsultService",
                    5000, 10000, new BigDecimal("700.00"), 7, 7),
            new BillingProperties.Worker(false, 5000, 120, 6),
            "http://localhost:3000"
    );

    @Test
    void parsesAcceptedObservedAndRejectedCdr() {
        String acceptedXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ApplicationResponse xmlns="urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2"
                                     xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
                                     xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
                    <cac:DocumentResponse>
                        <cac:Response>
                            <cbc:ResponseCode>0</cbc:ResponseCode>
                            <cbc:Description>La Factura F001-00000001 ha sido aceptada</cbc:Description>
                        </cac:Response>
                    </cac:DocumentResponse>
                </ApplicationResponse>
                """;
        var acc = cdrParser.parse(acceptedXml.getBytes(StandardCharsets.UTF_8));
        assertTrue(acc.accepted());
        assertFalse(acc.hasObservations());
        assertEquals("0", acc.responseCode());

        String observedXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ApplicationResponse xmlns="urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2"
                                     xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
                                     xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
                    <cac:DocumentResponse>
                        <cac:Response>
                            <cbc:ResponseCode>0</cbc:ResponseCode>
                            <cbc:Description>Aceptada con observaciones</cbc:Description>
                        </cac:Response>
                    </cac:DocumentResponse>
                    <cbc:Note>4014 - El RUC del receptor figura como no habido</cbc:Note>
                </ApplicationResponse>
                """;
        var obs = cdrParser.parse(observedXml.getBytes(StandardCharsets.UTF_8));
        assertTrue(obs.accepted());
        assertTrue(obs.hasObservations());
        assertEquals(1, obs.notes().size());

        String rejectedXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ApplicationResponse xmlns="urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2"
                                     xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
                                     xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
                    <cac:DocumentResponse>
                        <cac:Response>
                            <cbc:ResponseCode>2324</cbc:ResponseCode>
                            <cbc:Description>El XML no cumple validación</cbc:Description>
                        </cac:Response>
                    </cac:DocumentResponse>
                </ApplicationResponse>
                """;
        var rej = cdrParser.parse(rejectedXml.getBytes(StandardCharsets.UTF_8));
        assertFalse(rej.accepted());
        assertEquals("2324", rej.responseCode());
    }

    @Test
    void rejectsXxeAndPathTraversalZip() throws Exception {
        String xxePayload = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
                <ApplicationResponse xmlns="urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2">
                    <cbc:Note xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">&xxe;</cbc:Note>
                </ApplicationResponse>
                """;
        assertThrows(ApiException.class, () -> cdrParser.parse(xxePayload.getBytes(StandardCharsets.UTF_8)));

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("../../evil.xml"));
            zos.write("<xml/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        ApiException ex = assertThrows(ApiException.class, () -> zipService.extractCdrXml(baos.toByteArray()));
        assertEquals("UNSAFE_CDR_ZIP", ex.getErrorCode());
    }

    @Test
    void classifiesSoapFaultsAndBlocksSsrfEndpoints() {
        var adapter = new TestableSoapAdapter(props, zipService, cdrParser);

        String fault2800 = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><soap:Fault><faultcode>soap-env:Client.2800</faultcode><faultstring>Tipo documento receptor no permitido</faultstring></soap:Fault></soap:Body>
                </soap:Envelope>
                """;
        var res2800 = adapter.parse("sendBill", 500, fault2800);
        assertInstanceOf(SunatDispatchResult.Rejected.class, res2800);
        assertEquals("2800", ((SunatDispatchResult.Rejected) res2800).errorCode());

        String fault1033 = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><soap:Fault><faultcode>soap-env:Client.1033</faultcode><faultstring>El comprobante fue registrado previamente</faultstring></soap:Fault></soap:Body>
                </soap:Envelope>
                """;
        var res1033 = adapter.parse("sendBill", 500, fault1033);
        assertInstanceOf(SunatDispatchResult.UncertainTransport.class, res1033);
        assertEquals("1033", ((SunatDispatchResult.UncertainTransport) res1033).errorCode());
        assertFalse(((SunatDispatchResult.UncertainTransport) res1033).transientRetryable());

        // SSRF check
        ApiException ssrfEx = assertThrows(ApiException.class, () -> adapter.sendBill(
                new com.kiments.billing.sunat.client.SunatGatewayPort.DispatchRequest(
                        "test.zip", new byte[]{1, 2}, "https://evil.attacker.example/billService",
                        "20601234567", "MODDATOS", "MODDATOS")));
        assertEquals("SSRF_BLOCKED_ENDPOINT", ssrfEx.getErrorCode());
    }

    @Test
    void convertsAmountToSpanishWordsAndIgvFactor() {
        assertEquals("SON CIENTO DIECIOCHO CON 00/100 SOLES",
                MoneyCalculator.amountInWordsPen(new BigDecimal("118.00")));
        assertEquals("SON MIL DOSCIENTOS CINCUENTA CON 45/100 SOLES",
                MoneyCalculator.amountInWordsPen(new BigDecimal("1250.45")));
        assertEquals(new BigDecimal("1.180000"), MoneyCalculator.igvFactor(new BigDecimal("18.00")));
    }

    private static class TestableSoapAdapter extends SunatSoapGatewayAdapter {
        TestableSoapAdapter(BillingProperties p, ZipPackageService z, CdrParser c) {
            super(p, z, c);
        }

        SunatDispatchResult parse(String op, int status, String xml) {
            return super.parseSoapResponseForTest(op, status, xml);
        }
    }
}
