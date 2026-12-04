package com.kiments.billing.sunat.xml;

import com.kiments.billing.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Parser endurecido (sin XXE) del XML ApplicationResponse (CDR) emitido por SUNAT.
 */
@Component
public class CdrParser {

    private static final String CBC_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";

    public record ParsedCdr(
            String responseCode,
            String description,
            List<String> notes,
            boolean accepted,
            boolean hasObservations
    ) {}

    public ParsedCdr parse(byte[] cdrXmlBytes) {
        try {
            var dbf = SecureXmlHelper.newSecureDocumentBuilderFactory();
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(cdrXmlBytes));

            String rootName = doc.getDocumentElement().getLocalName();
            if (!"ApplicationResponse".equals(rootName)) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "INVALID_CDR_XML",
                        "El XML devuelto por SUNAT no corresponde a ApplicationResponse");
            }

            String responseCode = firstText(doc, "ResponseCode");
            if (responseCode == null || responseCode.isBlank()) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "INVALID_CDR_RESPONSE_CODE",
                        "El CDR no contiene cbc:ResponseCode");
            }
            String description = firstText(doc, "Description");

            List<String> notes = new ArrayList<>();
            NodeList noteNodes = doc.getElementsByTagNameNS(CBC_NS, "Note");
            for (int i = 0; i < noteNodes.getLength(); i++) {
                String text = noteNodes.item(i).getTextContent();
                if (text != null && !text.isBlank()) {
                    notes.add(text.trim());
                }
            }

            boolean accepted = "0".equals(responseCode.trim());
            boolean hasObservations = accepted && !notes.isEmpty();
            return new ParsedCdr(responseCode.trim(), description, notes, accepted, hasObservations);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "MALFORMED_CDR_XML",
                    "No se pudo interpretar el XML del CDR recibido de SUNAT");
        }
    }

    private String firstText(Document doc, String localName) {
        NodeList list = doc.getElementsByTagNameNS(CBC_NS, localName);
        if (list.getLength() > 0 && list.item(0).getTextContent() != null) {
            return list.item(0).getTextContent().trim();
        }
        return null;
    }
}
