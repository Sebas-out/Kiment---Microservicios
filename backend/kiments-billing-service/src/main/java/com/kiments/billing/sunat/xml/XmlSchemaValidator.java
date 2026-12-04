package com.kiments.billing.sunat.xml;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.invoice.Invoice;
import com.kiments.billing.invoice.InvoiceType;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.w3c.dom.ls.LSInput;
import org.w3c.dom.ls.LSResourceResolver;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Validador local oficial contra esquemas XSD OASIS UBL 2.1 versionados en classpath
 * (deshabilita descarga remota y entidades externas) y verificador de reglas fiscales SUNAT
 * para el alcance Factura (01), Boleta (03), SummaryDocuments (RC) y VoidedDocuments (RA).
 */
@Component
public class XmlSchemaValidator {

    private static final String UBL_INVOICE_XSD = "/xsd/ubl21/maindoc/UBL-Invoice-2.1.xsd";
    private static final String UBL_APP_RESPONSE_XSD = "/xsd/ubl21/maindoc/UBL-ApplicationResponse-2.1.xsd";
    private static final String UBL_INVOICE_NS = "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";
    private static final String CBC_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    private static final String DS_NS = "http://www.w3.org/2000/09/xmldsig#";

    private static final Map<String, String> BUNDLED_COMMON_XSD = Map.ofEntries(
            Map.entry("UBL-CommonAggregateComponents-2.1.xsd", "/xsd/ubl21/common/UBL-CommonAggregateComponents-2.1.xsd"),
            Map.entry("UBL-CommonBasicComponents-2.1.xsd", "/xsd/ubl21/common/UBL-CommonBasicComponents-2.1.xsd"),
            Map.entry("UBL-CommonExtensionComponents-2.1.xsd", "/xsd/ubl21/common/UBL-CommonExtensionComponents-2.1.xsd"),
            Map.entry("UBL-ExtensionContentDataType-2.1.xsd", "/xsd/ubl21/common/UBL-ExtensionContentDataType-2.1.xsd"),
            Map.entry("UBL-QualifiedDataTypes-2.1.xsd", "/xsd/ubl21/common/UBL-QualifiedDataTypes-2.1.xsd"),
            Map.entry("UBL-UnqualifiedDataTypes-2.1.xsd", "/xsd/ubl21/common/UBL-UnqualifiedDataTypes-2.1.xsd"),
            Map.entry("UBL-CommonSignatureComponents-2.1.xsd", "/xsd/ubl21/common/UBL-CommonSignatureComponents-2.1.xsd"),
            Map.entry("UBL-SignatureAggregateComponents-2.1.xsd", "/xsd/ubl21/common/UBL-SignatureAggregateComponents-2.1.xsd"),
            Map.entry("UBL-SignatureBasicComponents-2.1.xsd", "/xsd/ubl21/common/UBL-SignatureBasicComponents-2.1.xsd"),
            Map.entry("CCTS_CCT_SchemaModule-2.1.xsd", "/xsd/ubl21/common/CCTS_CCT_SchemaModule-2.1.xsd"),
            Map.entry("UBL-XAdESv132-2.1.xsd", "/xsd/ubl21/common/UBL-XAdESv132-2.1.xsd"),
            Map.entry("UBL-XAdESv141-2.1.xsd", "/xsd/ubl21/common/UBL-XAdESv141-2.1.xsd"),
            Map.entry("UBL-xmldsig-core-schema-2.1.xsd", "/xsd/ubl21/common/UBL-xmldsig-core-schema-2.1.xsd"),
            Map.entry("UBL-CoreComponentParameters-2.1.xsd", "/xsd/ubl21/common/UBL-CoreComponentParameters-2.1.xsd")
    );

    private final Schema invoiceSchema;
    private final Schema applicationResponseSchema;

    public XmlSchemaValidator() {
        this.invoiceSchema = compileSchema(UBL_INVOICE_XSD);
        this.applicationResponseSchema = compileSchema(UBL_APP_RESPONSE_XSD);
    }

    /**
     * Valida un XML Invoice UBL 2.1 (Factura 01 o Boleta 03, firmado o sin firmar) contra
     * el esquema oficial OASIS UBL-Invoice-2.1.xsd + UBL-xmldsig-core-schema-2.1.xsd en classpath local.
     */
    public void validateInvoiceXsd(byte[] xmlBytes) {
        validateAgainstSchema(invoiceSchema, xmlBytes, "UBL-Invoice-2.1.xsd");
    }

    /**
     * Valida un CDR (ApplicationResponse UBL 2.1) contra OASIS UBL-ApplicationResponse-2.1.xsd.
     */
    public void validateApplicationResponseXsd(byte[] xmlBytes) {
        validateAgainstSchema(applicationResponseSchema, xmlBytes, "UBL-ApplicationResponse-2.1.xsd");
    }

    /**
     * Verifica reglas estructurales, firma digital (cuando aplica) y reglas tributarias SUNAT
     * adicionales al XSD para Factura (01) y Boleta (03).
     */
    public void validateInvoiceSunatRules(Invoice inv, byte[] xmlBytes, boolean requireDigitalSignature) {
        validateInvoiceXsd(xmlBytes);

        Document doc = parseSecureDom(xmlBytes);
        Element root = doc.getDocumentElement();
        if (!UBL_INVOICE_NS.equals(root.getNamespaceURI()) || !"Invoice".equals(root.getLocalName())) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "INVALID_UBL_ROOT",
                    "Raíz XML inesperada para comprobante UBL 2.1");
        }

        assertFirstCbcText(doc, "UBLVersionID", "2.1");
        assertFirstCbcText(doc, "CustomizationID", "2.0");
        assertFirstCbcText(doc, "ProfileID", "0101");
        assertFirstCbcText(doc, "ID", inv.getFullDocumentNumber());
        assertFirstCbcText(doc, "InvoiceTypeCode", inv.getSunatDocTypeCode());
        assertFirstCbcText(doc, "DocumentCurrencyCode", "PEN");

        String expectedSeriesPrefix = inv.getDocumentType() == InvoiceType.FACTURA ? "F" : "B";
        if (!inv.getSeriesCode().startsWith(expectedSeriesPrefix)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_SERIES_PREFIX",
                    "La serie " + inv.getSeriesCode() + " no corresponde al tipo de comprobante " + inv.getDocumentType());
        }

        BigDecimal recomputedTotal = inv.getTaxableAmount().add(inv.getIgvAmount());
        if (recomputedTotal.compareTo(inv.getTotalAmount()) != 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "FISCAL_TOTAL_RECONCILIATION_ERROR",
                    "Descuadre entre base imponible (" + inv.getTaxableAmount() + ") + IGV ("
                            + inv.getIgvAmount() + ") y total (" + inv.getTotalAmount() + ")");
        }

        NodeList sigs = doc.getElementsByTagNameNS(DS_NS, "Signature");
        if (requireDigitalSignature && sigs.getLength() == 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "XML_SIGNATURE_MISSING",
                    "El XML UBL 2.1 requiere firma digital XMLDSig en modo REAL");
        }
    }

    /**
     * Valida estructura bien formada, namespace, elementos obligatorios y firma (en modo REAL)
     * para SummaryDocuments (RC) y VoidedDocuments (RA), cuyo esquema UBLPE es específico de SUNAT.
     */
    public void validateSummaryOrVoidStructure(
            byte[] xmlBytes,
            String expectedRootLocalName,
            String expectedNamespace,
            String expectedCode,
            boolean requireDigitalSignature) {
        Document doc = parseSecureDom(xmlBytes);
        Element root = doc.getDocumentElement();
        if (!expectedNamespace.equals(root.getNamespaceURI()) || !expectedRootLocalName.equals(root.getLocalName())) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "INVALID_SUNAT_BATCH_XML",
                    "Documento XML esperado: " + expectedRootLocalName + " en namespace " + expectedNamespace);
        }
        assertFirstCbcText(doc, "UBLVersionID", "2.0");
        assertFirstCbcText(doc, "ID", expectedCode);
        if (requireDigitalSignature && doc.getElementsByTagNameNS(DS_NS, "Signature").getLength() == 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "XML_SIGNATURE_MISSING",
                    "El documento " + expectedRootLocalName + " requiere firma XMLDSig en modo REAL");
        }
    }

    private void validateAgainstSchema(Schema schema, byte[] xmlBytes, String schemaName) {
        try {
            Validator validator = schema.newValidator();
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            List<String> errors = new ArrayList<>();
            validator.setErrorHandler(new ErrorHandler() {
                @Override
                public void warning(SAXParseException exception) {}

                @Override
                public void error(SAXParseException exception) {
                    errors.add("L" + exception.getLineNumber() + ": " + exception.getMessage());
                }

                @Override
                public void fatalError(SAXParseException exception) {
                    errors.add("FATAL L" + exception.getLineNumber() + ": " + exception.getMessage());
                }
            });
            validator.validate(new StreamSource(new ByteArrayInputStream(xmlBytes)));
            if (!errors.isEmpty()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "XSD_VALIDATION_FAILED",
                        "El XML no cumple el esquema oficial " + schemaName + ": " + String.join(" | ", errors));
            }
        } catch (ApiException ex) {
            throw ex;
        } catch (SAXException | IOException ex) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "XSD_VALIDATION_FAILED",
                    "Error validando XML contra " + schemaName + ": " + ex.getMessage());
        }
    }

    private Document parseSecureDom(byte[] xmlBytes) {
        try {
            var dbf = SecureXmlHelper.newSecureDocumentBuilderFactory();
            return dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xmlBytes));
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MALFORMED_XML",
                    "XML mal formado o rechazado por política de seguridad XML: " + ex.getMessage());
        }
    }

    private void assertFirstCbcText(Document doc, String localName, String expected) {
        NodeList list = doc.getElementsByTagNameNS(CBC_NS, localName);
        if (list.getLength() == 0 || list.item(0).getTextContent() == null
                || !expected.equals(list.item(0).getTextContent().trim())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SUNAT_XML_RULE_VIOLATION",
                    "Regla UBL/SUNAT incumplida: cbc:" + localName + " debía ser '" + expected + "'");
        }
    }

    private Schema compileSchema(String classpathMainDoc) {
        try {
            SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setResourceResolver(new LocalClasspathXsdResolver());
            ClassPathResource resource = new ClassPathResource(classpathMainDoc);
            try (InputStream is = resource.getInputStream()) {
                return factory.newSchema(new StreamSource(is, "classpath:" + classpathMainDoc));
            }
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo compilar el esquema XSD local " + classpathMainDoc, ex);
        }
    }

    private static final class LocalClasspathXsdResolver implements LSResourceResolver {
        @Override
        public LSInput resolveResource(String type, String namespaceURI, String publicId, String systemId, String baseURI) {
            if (systemId == null || systemId.isBlank()) {
                return null;
            }
            if (systemId.startsWith("http://") || systemId.startsWith("https://") || systemId.startsWith("ftp://")) {
                throw new SecurityException("Resolución remota XSD bloqueada por política local: " + systemId);
            }
            String fileName = systemId.contains("/") ? systemId.substring(systemId.lastIndexOf('/') + 1) : systemId;
            String classpathLocation = BUNDLED_COMMON_XSD.get(fileName);
            if (classpathLocation == null) {
                throw new SecurityException("Recurso XSD no autorizado o no versionado en classpath: " + systemId);
            }
            try {
                ClassPathResource res = new ClassPathResource(classpathLocation);
                return new ClasspathLsInput(publicId, "classpath:" + classpathLocation, res.getInputStream());
            } catch (IOException ex) {
                throw new IllegalStateException("No se pudo abrir recurso XSD local " + classpathLocation, ex);
            }
        }
    }

    private static final class ClasspathLsInput implements LSInput {
        private final String publicId;
        private final String systemId;
        private final InputStream byteStream;

        ClasspathLsInput(String publicId, String systemId, InputStream byteStream) {
            this.publicId = publicId;
            this.systemId = systemId;
            this.byteStream = byteStream;
        }

        @Override public Reader getCharacterStream() { return null; }
        @Override public void setCharacterStream(Reader characterStream) {}
        @Override public InputStream getByteStream() { return byteStream; }
        @Override public void setByteStream(InputStream byteStream) {}
        @Override public String getStringData() { return null; }
        @Override public void setStringData(String stringData) {}
        @Override public String getSystemId() { return systemId; }
        @Override public void setSystemId(String systemId) {}
        @Override public String getPublicId() { return publicId; }
        @Override public void setPublicId(String publicId) {}
        @Override public String getBaseURI() { return null; }
        @Override public void setBaseURI(String baseURI) {}
        @Override public String getEncoding() { return "UTF-8"; }
        @Override public void setEncoding(String encoding) {}
        @Override public boolean getCertifiedText() { return true; }
        @Override public void setCertifiedText(boolean certifiedText) {}
    }
}
