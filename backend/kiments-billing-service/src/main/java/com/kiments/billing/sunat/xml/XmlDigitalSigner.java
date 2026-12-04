package com.kiments.billing.sunat.xml;

import com.kiments.billing.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.crypto.dsig.*;
import javax.xml.crypto.dsig.dom.DOMSignContext;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.crypto.dsig.keyinfo.KeyInfo;
import javax.xml.crypto.dsig.keyinfo.KeyInfoFactory;
import javax.xml.crypto.dsig.keyinfo.X509Data;
import javax.xml.crypto.dsig.spec.C14NMethodParameterSpec;
import javax.xml.crypto.dsig.spec.TransformParameterSpec;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.List;

/**
 * Firma digital XMLDSig envuelta (Enveloped Signature, RSA-SHA256) conforme al estándar JSR-105
 * del JDK 21 y especificación técnica de SUNAT SEE del Contribuyente.
 */
@Component
public class XmlDigitalSigner {

    private static final String EXT_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2";
    private static final String DS_NS = "http://www.w3.org/2000/09/xmldsig#";
    private static final String RSA_SHA256_URI = "http://www.w3.org/2001/04/xmldsig-more#rsa-sha256";

    public record SignedXmlResult(
            byte[] signedXmlBytes,
            String digestValue,
            String signatureValue
    ) {}

    public SignedXmlResult sign(byte[] unsignedXmlBytes, PrivateKey privateKey, X509Certificate certificate) {
        try {
            var dbf = SecureXmlHelper.newSecureDocumentBuilderFactory();
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(unsignedXmlBytes));

            Element extensionContent = findFirstExtensionContent(doc);
            if (extensionContent == null) {
                throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "XML_MISSING_EXTENSION_CONTENT",
                        "El XML UBL no contiene el nodo ext:ExtensionContent requerido para la firma");
            }

            XMLSignatureFactory fac = XMLSignatureFactory.getInstance("DOM");
            Reference ref = fac.newReference(
                    "",
                    fac.newDigestMethod(DigestMethod.SHA256, null),
                    List.of(fac.newTransform(Transform.ENVELOPED, (TransformParameterSpec) null)),
                    null,
                    null
            );

            SignedInfo signedInfo = fac.newSignedInfo(
                    fac.newCanonicalizationMethod(CanonicalizationMethod.EXCLUSIVE, (C14NMethodParameterSpec) null),
                    fac.newSignatureMethod(RSA_SHA256_URI, null),
                    List.of(ref)
            );

            KeyInfoFactory kif = fac.getKeyInfoFactory();
            X509Data x509Data = kif.newX509Data(List.of(certificate));
            KeyInfo keyInfo = kif.newKeyInfo(List.of(x509Data));

            XMLSignature signature = fac.newXMLSignature(signedInfo, keyInfo, null, "SignatureSP", null);
            DOMSignContext dsc = new DOMSignContext(privateKey, extensionContent);
            dsc.setDefaultNamespacePrefix("ds");
            signature.sign(dsc);

            String digestValue = extractFirstText(doc, "DigestValue");
            String signatureValue = extractFirstText(doc, "SignatureValue");

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            var transformer = SecureXmlHelper.newSecureTransformer(false);
            transformer.transform(new DOMSource(doc), new StreamResult(baos));

            return new SignedXmlResult(baos.toByteArray(), digestValue, signatureValue);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "XML_SIGNING_FAILED",
                    "Error al firmar digitalmente el documento XML: " + ex.getMessage());
        }
    }

    /**
     * Verifica criptográficamente la firma XMLDSig de un documento firmado.
     */
    public boolean verify(byte[] signedXmlBytes, PublicKey expectedPublicKey) {
        try {
            var dbf = SecureXmlHelper.newSecureDocumentBuilderFactory();
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(signedXmlBytes));
            NodeList signatures = doc.getElementsByTagNameNS(DS_NS, "Signature");
            if (signatures.getLength() == 0) {
                return false;
            }
            DOMValidateContext valContext = new DOMValidateContext(expectedPublicKey, signatures.item(0));
            valContext.setProperty("org.jcp.xml.dsig.secureValidation", Boolean.TRUE);
            XMLSignatureFactory fac = XMLSignatureFactory.getInstance("DOM");
            XMLSignature signature = fac.unmarshalXMLSignature(valContext);
            return signature.validate(valContext);
        } catch (Exception ex) {
            return false;
        }
    }

    /**
     * Calcula el resumen base64 SHA-256 sin certificado cuando se ejecuta en modo SIMULADO sin certificado.
     */
    public String computeSimulatedDigest(byte[] xmlBytes) {
        try {
            var md = java.security.MessageDigest.getInstance("SHA-256");
            return Base64.getEncoder().encodeToString(md.digest(xmlBytes));
        } catch (Exception ex) {
            return Base64.getEncoder().encodeToString("SIMULATED".getBytes(StandardCharsets.UTF_8));
        }
    }

    private Element findFirstExtensionContent(Document doc) {
        NodeList nodes = doc.getElementsByTagNameNS(EXT_NS, "ExtensionContent");
        if (nodes.getLength() > 0 && nodes.item(0) instanceof Element el) {
            return el;
        }
        NodeList fallback = doc.getElementsByTagName("ext:ExtensionContent");
        if (fallback.getLength() > 0 && fallback.item(0) instanceof Element el) {
            return el;
        }
        return null;
    }

    private String extractFirstText(Document doc, String localName) {
        NodeList list = doc.getElementsByTagNameNS(DS_NS, localName);
        if (list.getLength() > 0) {
            String text = list.item(0).getTextContent();
            return text != null ? text.replaceAll("\\s+", "") : null;
        }
        return null;
    }
}
