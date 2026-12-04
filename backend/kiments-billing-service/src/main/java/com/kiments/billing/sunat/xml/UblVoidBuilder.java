package com.kiments.billing.sunat.xml;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.invoice.Invoice;
import com.kiments.billing.invoice.VoidCommunication;
import com.kiments.billing.invoice.VoidCommunicationItem;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;

/**
 * Constructor XML oficial SUNAT para Comunicación de Baja (VoidedDocuments 1.0, RA-YYYYMMDD-#####).
 */
@Component
public class UblVoidBuilder {

    private static final String VOID_NS = "urn:sunat:names:specification:ubl:peru:schema:xsd:VoidedDocuments-1";
    private static final String CAC_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    private static final String CBC_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    private static final String DS_NS = "http://www.w3.org/2000/09/xmldsig#";
    private static final String EXT_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2";
    private static final String SAC_NS = "urn:sunat:names:specification:ubl:peru:schema:xsd:SunatAggregateComponents-1";

    public byte[] buildUnsignedVoidXml(VoidCommunication voidComm) {
        try {
            var dbf = SecureXmlHelper.newSecureDocumentBuilderFactory();
            Document doc = dbf.newDocumentBuilder().newDocument();

            Element root = doc.createElementNS(VOID_NS, "VoidedDocuments");
            root.setAttribute("xmlns:cac", CAC_NS);
            root.setAttribute("xmlns:cbc", CBC_NS);
            root.setAttribute("xmlns:ds", DS_NS);
            root.setAttribute("xmlns:ext", EXT_NS);
            root.setAttribute("xmlns:sac", SAC_NS);
            doc.appendChild(root);

            Element ublExts = doc.createElementNS(EXT_NS, "ext:UBLExtensions");
            Element ublExt = doc.createElementNS(EXT_NS, "ext:UBLExtension");
            ublExt.appendChild(doc.createElementNS(EXT_NS, "ext:ExtensionContent"));
            ublExts.appendChild(ublExt);
            root.appendChild(ublExts);

            appendCbc(doc, root, "UBLVersionID", "2.0");
            appendCbc(doc, root, "CustomizationID", "1.0");
            appendCbc(doc, root, "ID", voidComm.getVoidCode());
            appendCbc(doc, root, "ReferenceDate", voidComm.getReferenceDate().format(DateTimeFormatter.ISO_LOCAL_DATE));
            appendCbc(doc, root, "IssueDate", voidComm.getIssueDate().format(DateTimeFormatter.ISO_LOCAL_DATE));

            var company = voidComm.getCompany();

            Element sig = doc.createElementNS(CAC_NS, "cac:Signature");
            appendCbc(doc, sig, "ID", "IDSignSP");
            Element sParty = doc.createElementNS(CAC_NS, "cac:SignatoryParty");
            Element pId = doc.createElementNS(CAC_NS, "cac:PartyIdentification");
            appendCbc(doc, pId, "ID", company.getRuc());
            sParty.appendChild(pId);
            Element pName = doc.createElementNS(CAC_NS, "cac:PartyName");
            appendCbc(doc, pName, "Name", company.getBusinessName());
            sParty.appendChild(pName);
            sig.appendChild(sParty);
            Element dsa = doc.createElementNS(CAC_NS, "cac:DigitalSignatureAttachment");
            Element extRef = doc.createElementNS(CAC_NS, "cac:ExternalReference");
            appendCbc(doc, extRef, "URI", "#SignatureSP");
            dsa.appendChild(extRef);
            sig.appendChild(dsa);
            root.appendChild(sig);

            Element supplier = doc.createElementNS(CAC_NS, "cac:AccountingSupplierParty");
            appendCbc(doc, supplier, "CustomerAssignedAccountID", company.getRuc());
            appendCbc(doc, supplier, "AdditionalAccountID", "6");
            Element supParty = doc.createElementNS(CAC_NS, "cac:Party");
            Element legal = doc.createElementNS(CAC_NS, "cac:PartyLegalEntity");
            Element regName = doc.createElementNS(CBC_NS, "cbc:RegistrationName");
            regName.appendChild(doc.createCDATASection(company.getBusinessName()));
            legal.appendChild(regName);
            supParty.appendChild(legal);
            supplier.appendChild(supParty);
            root.appendChild(supplier);

            for (VoidCommunicationItem item : voidComm.getItems()) {
                Invoice inv = item.getInvoice();
                Element line = doc.createElementNS(SAC_NS, "sac:VoidedDocumentsLine");
                appendCbc(doc, line, "LineID", String.valueOf(item.getLineNumber()));
                appendCbc(doc, line, "DocumentTypeCode", inv.getSunatDocTypeCode());

                Element serial = doc.createElementNS(SAC_NS, "sac:DocumentSerialID");
                serial.setTextContent(inv.getSeriesCode());
                line.appendChild(serial);

                Element num = doc.createElementNS(SAC_NS, "sac:DocumentNumberID");
                num.setTextContent(String.valueOf(inv.getCorrelativeNumber()));
                line.appendChild(num);

                Element reason = doc.createElementNS(SAC_NS, "sac:VoidReasonDescription");
                reason.appendChild(doc.createCDATASection(item.getReason()));
                line.appendChild(reason);

                root.appendChild(line);
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            var transformer = SecureXmlHelper.newSecureTransformer(false);
            transformer.transform(new DOMSource(doc), new StreamResult(baos));
            return baos.toByteArray();
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "VOID_UBL_BUILD_ERROR",
                    "Error al construir XML de Comunicación de Baja: " + ex.getMessage());
        }
    }

    private Element appendCbc(Document doc, Element parent, String localName, String value) {
        Element e = doc.createElementNS(CBC_NS, "cbc:" + localName);
        e.setTextContent(value);
        parent.appendChild(e);
        return e;
    }
}
