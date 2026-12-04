package com.kiments.billing.sunat.xml;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.invoice.DailySummary;
import com.kiments.billing.invoice.DailySummaryItem;
import com.kiments.billing.invoice.Invoice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;

/**
 * Constructor XML oficial SUNAT para Resumen Diario de Boletas (SummaryDocuments 1.1, RC-YYYYMMDD-#####).
 */
@Component
public class UblSummaryBuilder {

    private static final String SUMMARY_NS = "urn:sunat:names:specification:ubl:peru:schema:xsd:SummaryDocuments-1";
    private static final String CAC_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    private static final String CBC_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    private static final String DS_NS = "http://www.w3.org/2000/09/xmldsig#";
    private static final String EXT_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2";
    private static final String SAC_NS = "urn:sunat:names:specification:ubl:peru:schema:xsd:SunatAggregateComponents-1";

    public byte[] buildUnsignedSummaryXml(DailySummary summary) {
        try {
            var dbf = SecureXmlHelper.newSecureDocumentBuilderFactory();
            Document doc = dbf.newDocumentBuilder().newDocument();

            Element root = doc.createElementNS(SUMMARY_NS, "SummaryDocuments");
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
            appendCbc(doc, root, "CustomizationID", "1.1");
            appendCbc(doc, root, "ID", summary.getSummaryCode());
            appendCbc(doc, root, "ReferenceDate", summary.getReferenceDate().format(DateTimeFormatter.ISO_LOCAL_DATE));
            appendCbc(doc, root, "IssueDate", summary.getIssueDate().format(DateTimeFormatter.ISO_LOCAL_DATE));

            var company = summary.getCompany();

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

            for (DailySummaryItem item : summary.getItems()) {
                Invoice inv = item.getInvoice();
                Element line = doc.createElementNS(SAC_NS, "sac:SummaryDocumentsLine");
                appendCbc(doc, line, "LineID", String.valueOf(item.getLineNumber()));
                appendCbc(doc, line, "DocumentTypeCode", inv.getSunatDocTypeCode());
                appendCbc(doc, line, "ID", inv.getFullDocumentNumber());

                Element cust = doc.createElementNS(CAC_NS, "cac:AccountingCustomerParty");
                String custDoc = inv.getCustomerDocNumber() != null && !inv.getCustomerDocNumber().isBlank()
                        ? inv.getCustomerDocNumber() : "00000000";
                appendCbc(doc, cust, "CustomerAssignedAccountID", custDoc);
                appendCbc(doc, cust, "AdditionalAccountID", inv.getCustomerDocTypeCode());
                line.appendChild(cust);

                Element status = doc.createElementNS(CAC_NS, "cac:Status");
                appendCbc(doc, status, "ConditionCode", item.getStatusCode());
                line.appendChild(status);

                Element totalAmt = doc.createElementNS(SAC_NS, "sac:TotalAmount");
                totalAmt.setAttribute("currencyID", inv.getCurrencyCode());
                totalAmt.setTextContent(inv.getTotalAmount().toPlainString());
                line.appendChild(totalAmt);

                Element billingPay = doc.createElementNS(SAC_NS, "sac:BillingPayment");
                Element paidAmt = appendCbc(doc, billingPay, "PaidAmount", inv.getTaxableAmount().toPlainString());
                paidAmt.setAttribute("currencyID", inv.getCurrencyCode());
                appendCbc(doc, billingPay, "InstructionID", "01");
                line.appendChild(billingPay);

                Element taxTotal = doc.createElementNS(CAC_NS, "cac:TaxTotal");
                Element taxAmt = appendCbc(doc, taxTotal, "TaxAmount", inv.getIgvAmount().toPlainString());
                taxAmt.setAttribute("currencyID", inv.getCurrencyCode());
                Element taxSub = doc.createElementNS(CAC_NS, "cac:TaxSubtotal");
                Element subAmt = appendCbc(doc, taxSub, "TaxAmount", inv.getIgvAmount().toPlainString());
                subAmt.setAttribute("currencyID", inv.getCurrencyCode());
                Element cat = doc.createElementNS(CAC_NS, "cac:TaxCategory");
                appendCbc(doc, cat, "Percent", inv.getIgvRate().toPlainString());
                Element scheme = doc.createElementNS(CAC_NS, "cac:TaxScheme");
                appendCbc(doc, scheme, "ID", "1000");
                appendCbc(doc, scheme, "Name", "IGV");
                appendCbc(doc, scheme, "TaxTypeCode", "VAT");
                cat.appendChild(scheme);
                taxSub.appendChild(cat);
                taxTotal.appendChild(taxSub);
                line.appendChild(taxTotal);

                root.appendChild(line);
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            var transformer = SecureXmlHelper.newSecureTransformer(false);
            transformer.transform(new DOMSource(doc), new StreamResult(baos));
            return baos.toByteArray();
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "SUMMARY_UBL_BUILD_ERROR",
                    "Error al construir XML de Resumen Diario: " + ex.getMessage());
        }
    }

    private Element appendCbc(Document doc, Element parent, String localName, String value) {
        Element e = doc.createElementNS(CBC_NS, "cbc:" + localName);
        e.setTextContent(value);
        parent.appendChild(e);
        return e;
    }
}
