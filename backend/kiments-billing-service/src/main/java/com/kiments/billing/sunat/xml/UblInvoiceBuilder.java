package com.kiments.billing.sunat.xml;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.invoice.Invoice;
import com.kiments.billing.invoice.InvoiceInstallment;
import com.kiments.billing.invoice.InvoiceLine;
import com.kiments.billing.invoice.PaymentCondition;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;

/**
 * Constructor UBL 2.1 oficial SUNAT para Factura (01) y Boleta de Venta (03).
 */
@Component
public class UblInvoiceBuilder {

    private static final String UBL_INVOICE_NS = "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";
    private static final String CAC_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    private static final String CBC_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    private static final String DS_NS = "http://www.w3.org/2000/09/xmldsig#";
    private static final String EXT_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2";

    public byte[] buildUnsignedInvoiceXml(Invoice inv) {
        return buildUnsignedInvoiceXml(inv, true);
    }

    public byte[] buildUnsignedInvoiceXml(Invoice inv, boolean includeSignatureContainer) {
        try {
            var dbf = SecureXmlHelper.newSecureDocumentBuilderFactory();
            Document doc = dbf.newDocumentBuilder().newDocument();

            Element root = doc.createElementNS(UBL_INVOICE_NS, "Invoice");
            root.setAttribute("xmlns:cac", CAC_NS);
            root.setAttribute("xmlns:cbc", CBC_NS);
            root.setAttribute("xmlns:ds", DS_NS);
            root.setAttribute("xmlns:ext", EXT_NS);
            doc.appendChild(root);

            // 1. UBLExtensions placeholder para firma XMLDSig (solo cuando se firmará)
            if (includeSignatureContainer) {
                Element ublExts = el(doc, EXT_NS, "ext:UBLExtensions");
                Element ublExt = el(doc, EXT_NS, "ext:UBLExtension");
                ublExt.appendChild(el(doc, EXT_NS, "ext:ExtensionContent"));
                ublExts.appendChild(ublExt);
                root.appendChild(ublExts);
            }

            // 2. Cabecera UBL 2.1
            appendCbc(doc, root, "UBLVersionID", "2.1");
            appendCbc(doc, root, "CustomizationID", "2.0");

            Element profileId = appendCbc(doc, root, "ProfileID", inv.getOperationTypeCode());
            profileId.setAttribute("schemeName", "Tipo de Operacion");
            profileId.setAttribute("schemeAgencyName", "PE:SUNAT");
            profileId.setAttribute("schemeURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo51");

            appendCbc(doc, root, "ID", inv.getFullDocumentNumber());
            appendCbc(doc, root, "IssueDate", inv.getIssueDate().format(DateTimeFormatter.ISO_LOCAL_DATE));
            appendCbc(doc, root, "IssueTime", inv.getIssueTime().format(DateTimeFormatter.ofPattern("HH:mm:ss")));

            Element invType = appendCbc(doc, root, "InvoiceTypeCode", inv.getSunatDocTypeCode());
            invType.setAttribute("listID", inv.getOperationTypeCode());
            invType.setAttribute("listName", "Tipo de Documento");
            invType.setAttribute("listAgencyName", "PE:SUNAT");
            invType.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo01");

            Element note = appendCbc(doc, root, "Note", inv.getAmountInWords());
            note.setAttribute("languageLocaleID", "1000");

            Element currency = appendCbc(doc, root, "DocumentCurrencyCode", inv.getCurrencyCode());
            currency.setAttribute("listID", "ISO 4217 Alpha");
            currency.setAttribute("listName", "Currency");
            currency.setAttribute("listAgencyName", "United Nations Economic Commission for Europe");

            appendCbc(doc, root, "LineCountNumeric", String.valueOf(inv.getLines().size()));

            // 3. Referencia de firma
            appendSignatureMetadata(doc, root, inv);

            // 4. Emisor (AccountingSupplierParty)
            appendSupplier(doc, root, inv);

            // 5. Cliente / Adquirente (AccountingCustomerParty)
            appendCustomer(doc, root, inv);

            // 6. Forma de pago (Contado o Crédito con cuotas)
            appendPaymentTerms(doc, root, inv);

            // 7. Impuestos totales (TaxTotal)
            appendHeaderTaxTotal(doc, root, inv);

            // 8. Totales monetarios (LegalMonetaryTotal)
            appendMonetaryTotal(doc, root, inv);

            // 9. Líneas (InvoiceLine)
            for (InvoiceLine line : inv.getLines()) {
                appendInvoiceLine(doc, root, inv, line);
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            var transformer = SecureXmlHelper.newSecureTransformer(false);
            transformer.transform(new DOMSource(doc), new StreamResult(baos));
            return baos.toByteArray();
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "UBL_BUILD_ERROR",
                    "Error al construir XML UBL 2.1 del comprobante: " + ex.getMessage());
        }
    }

    private void appendSignatureMetadata(Document doc, Element root, Invoice inv) {
        Element sig = el(doc, CAC_NS, "cac:Signature");
        appendCbc(doc, sig, "ID", "IDSignSP");

        Element party = el(doc, CAC_NS, "cac:SignatoryParty");
        Element partyId = el(doc, CAC_NS, "cac:PartyIdentification");
        appendCbc(doc, partyId, "ID", inv.getIssuerRuc());
        party.appendChild(partyId);
        Element partyName = el(doc, CAC_NS, "cac:PartyName");
        partyName.appendChild(cdataCbc(doc, "Name", inv.getIssuerBusinessName()));
        party.appendChild(partyName);
        sig.appendChild(party);

        Element dsa = el(doc, CAC_NS, "cac:DigitalSignatureAttachment");
        Element extRef = el(doc, CAC_NS, "cac:ExternalReference");
        appendCbc(doc, extRef, "URI", "#SignatureSP");
        dsa.appendChild(extRef);
        sig.appendChild(dsa);

        root.appendChild(sig);
    }

    private void appendSupplier(Document doc, Element root, Invoice inv) {
        Element supplier = el(doc, CAC_NS, "cac:AccountingSupplierParty");
        Element party = el(doc, CAC_NS, "cac:Party");

        Element pId = el(doc, CAC_NS, "cac:PartyIdentification");
        Element id = appendCbc(doc, pId, "ID", inv.getIssuerRuc());
        id.setAttribute("schemeID", "6");
        id.setAttribute("schemeName", "Documento de Identidad");
        id.setAttribute("schemeAgencyName", "PE:SUNAT");
        id.setAttribute("schemeURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo06");
        party.appendChild(pId);

        Element pName = el(doc, CAC_NS, "cac:PartyName");
        pName.appendChild(cdataCbc(doc, "Name", inv.getIssuerTradeName()));
        party.appendChild(pName);

        Element legal = el(doc, CAC_NS, "cac:PartyLegalEntity");
        legal.appendChild(cdataCbc(doc, "RegistrationName", inv.getIssuerBusinessName()));

        Element regAddr = el(doc, CAC_NS, "cac:RegistrationAddress");
        Element ubigeo = appendCbc(doc, regAddr, "ID", inv.getIssuerUbigeo());
        ubigeo.setAttribute("schemeName", "Ubigeos");
        ubigeo.setAttribute("schemeAgencyName", "PE:INEI");
        Element addrType = appendCbc(doc, regAddr, "AddressTypeCode", inv.getIssuerEstablishmentCode());
        addrType.setAttribute("listAgencyName", "PE:SUNAT");
        addrType.setAttribute("listName", "Establecimientos anexos");

        Element addrLine = el(doc, CAC_NS, "cac:AddressLine");
        addrLine.appendChild(cdataCbc(doc, "Line", inv.getIssuerAddress()));
        regAddr.appendChild(addrLine);

        Element country = el(doc, CAC_NS, "cac:Country");
        Element cCode = appendCbc(doc, country, "IdentificationCode", "PE");
        cCode.setAttribute("listID", "ISO 3166-1");
        cCode.setAttribute("listAgencyName", "United Nations Economic Commission for Europe");
        cCode.setAttribute("listName", "Country");
        regAddr.appendChild(country);

        legal.appendChild(regAddr);
        party.appendChild(legal);
        supplier.appendChild(party);
        root.appendChild(supplier);
    }

    private void appendCustomer(Document doc, Element root, Invoice inv) {
        Element customer = el(doc, CAC_NS, "cac:AccountingCustomerParty");
        Element party = el(doc, CAC_NS, "cac:Party");

        String docNum = inv.getCustomerDocNumber() != null && !inv.getCustomerDocNumber().isBlank()
                ? inv.getCustomerDocNumber()
                : "-";
        Element pId = el(doc, CAC_NS, "cac:PartyIdentification");
        Element id = appendCbc(doc, pId, "ID", docNum);
        id.setAttribute("schemeID", inv.getCustomerDocTypeCode());
        id.setAttribute("schemeName", "Documento de Identidad");
        id.setAttribute("schemeAgencyName", "PE:SUNAT");
        id.setAttribute("schemeURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo06");
        party.appendChild(pId);

        Element legal = el(doc, CAC_NS, "cac:PartyLegalEntity");
        legal.appendChild(cdataCbc(doc, "RegistrationName", inv.getCustomerName()));
        if (inv.getCustomerAddress() != null && !inv.getCustomerAddress().isBlank()) {
            Element regAddr = el(doc, CAC_NS, "cac:RegistrationAddress");
            Element addrLine = el(doc, CAC_NS, "cac:AddressLine");
            addrLine.appendChild(cdataCbc(doc, "Line", inv.getCustomerAddress()));
            regAddr.appendChild(addrLine);
            Element country = el(doc, CAC_NS, "cac:Country");
            appendCbc(doc, country, "IdentificationCode", "PE");
            regAddr.appendChild(country);
            legal.appendChild(regAddr);
        }
        party.appendChild(legal);
        customer.appendChild(party);
        root.appendChild(customer);
    }

    private void appendPaymentTerms(Document doc, Element root, Invoice inv) {
        if (inv.getPaymentCondition() == PaymentCondition.CREDITO) {
            Element main = el(doc, CAC_NS, "cac:PaymentTerms");
            appendCbc(doc, main, "ID", "FormaPago");
            appendCbc(doc, main, "PaymentMeansID", "Credito");
            BigDecimal pending = inv.getCreditPendingAmount() != null ? inv.getCreditPendingAmount() : inv.getTotalAmount();
            Element amt = appendCbc(doc, main, "Amount", pending.toPlainString());
            amt.setAttribute("currencyID", inv.getCurrencyCode());
            root.appendChild(main);

            for (InvoiceInstallment inst : inv.getInstallments()) {
                Element quota = el(doc, CAC_NS, "cac:PaymentTerms");
                appendCbc(doc, quota, "ID", "FormaPago");
                appendCbc(doc, quota, "PaymentMeansID", inst.getCode());
                Element qAmt = appendCbc(doc, quota, "Amount", inst.getAmount().toPlainString());
                qAmt.setAttribute("currencyID", inv.getCurrencyCode());
                appendCbc(doc, quota, "PaymentDueDate", inst.getDueDate().format(DateTimeFormatter.ISO_LOCAL_DATE));
                root.appendChild(quota);
            }
        } else {
            Element main = el(doc, CAC_NS, "cac:PaymentTerms");
            appendCbc(doc, main, "ID", "FormaPago");
            appendCbc(doc, main, "PaymentMeansID", "Contado");
            root.appendChild(main);
        }
    }

    private void appendHeaderTaxTotal(Document doc, Element root, Invoice inv) {
        Element taxTotal = el(doc, CAC_NS, "cac:TaxTotal");
        Element taxAmt = appendCbc(doc, taxTotal, "TaxAmount", inv.getIgvAmount().toPlainString());
        taxAmt.setAttribute("currencyID", inv.getCurrencyCode());

        Element subtotal = el(doc, CAC_NS, "cac:TaxSubtotal");
        Element taxable = appendCbc(doc, subtotal, "TaxableAmount", inv.getTaxableAmount().toPlainString());
        taxable.setAttribute("currencyID", inv.getCurrencyCode());
        Element subTaxAmt = appendCbc(doc, subtotal, "TaxAmount", inv.getIgvAmount().toPlainString());
        subTaxAmt.setAttribute("currencyID", inv.getCurrencyCode());

        Element category = el(doc, CAC_NS, "cac:TaxCategory");
        Element scheme = el(doc, CAC_NS, "cac:TaxScheme");
        Element schemeId = appendCbc(doc, scheme, "ID", "1000");
        schemeId.setAttribute("schemeID", "UN/ECE 5153");
        schemeId.setAttribute("schemeAgencyID", "6");
        appendCbc(doc, scheme, "Name", "IGV");
        appendCbc(doc, scheme, "TaxTypeCode", "VAT");
        category.appendChild(scheme);
        subtotal.appendChild(category);
        taxTotal.appendChild(subtotal);

        root.appendChild(taxTotal);
    }

    private void appendMonetaryTotal(Document doc, Element root, Invoice inv) {
        Element lmt = el(doc, CAC_NS, "cac:LegalMonetaryTotal");
        Element lineExt = appendCbc(doc, lmt, "LineExtensionAmount", inv.getTaxableAmount().toPlainString());
        lineExt.setAttribute("currencyID", inv.getCurrencyCode());

        Element taxIncl = appendCbc(doc, lmt, "TaxInclusiveAmount", inv.getTotalAmount().toPlainString());
        taxIncl.setAttribute("currencyID", inv.getCurrencyCode());

        Element payable = appendCbc(doc, lmt, "PayableAmount", inv.getTotalAmount().toPlainString());
        payable.setAttribute("currencyID", inv.getCurrencyCode());

        root.appendChild(lmt);
    }

    private void appendInvoiceLine(Document doc, Element root, Invoice inv, InvoiceLine line) {
        Element invLine = el(doc, CAC_NS, "cac:InvoiceLine");
        appendCbc(doc, invLine, "ID", String.valueOf(line.getLineNumber()));

        Element qty = appendCbc(doc, invLine, "InvoicedQuantity", line.getQuantity().stripTrailingZeros().scale() <= 0
                ? line.getQuantity().setScale(0, RoundingMode.UNNECESSARY).toPlainString()
                : line.getQuantity().toPlainString());
        qty.setAttribute("unitCode", line.getUnitCode());
        qty.setAttribute("unitCodeListID", "UN/ECE rec 20");
        qty.setAttribute("unitCodeListAgencyName", "United Nations Economic Commission for Europe");

        Element lineExt = appendCbc(doc, invLine, "LineExtensionAmount", line.getLineExtensionAmount().toPlainString());
        lineExt.setAttribute("currencyID", inv.getCurrencyCode());

        // PricingReference (Precio unitario con IGV incluido, Catálogo 16 código 01)
        Element pricingRef = el(doc, CAC_NS, "cac:PricingReference");
        Element altPrice = el(doc, CAC_NS, "cac:AlternativeConditionPrice");
        BigDecimal effectiveUnitInclIgv = line.getLineTotalAmount()
                .divide(line.getQuantity(), 2, RoundingMode.HALF_UP);
        Element priceAmt = appendCbc(doc, altPrice, "PriceAmount", effectiveUnitInclIgv.toPlainString());
        priceAmt.setAttribute("currencyID", inv.getCurrencyCode());
        Element priceType = appendCbc(doc, altPrice, "PriceTypeCode", "01");
        priceType.setAttribute("listName", "Tipo de Precio");
        priceType.setAttribute("listAgencyName", "PE:SUNAT");
        priceType.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo16");
        pricingRef.appendChild(altPrice);
        invLine.appendChild(pricingRef);

        // Descuento de línea (código 00 - afecta base imponible) si existe
        if (line.getDiscountAmount() != null && line.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal factor = BigDecimal.ONE.add(inv.getIgvRate().divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP));
            BigDecimal netDisc = line.getDiscountAmount().divide(factor, 2, RoundingMode.HALF_UP);
            if (netDisc.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal baseBefore = line.getLineExtensionAmount().add(netDisc);
                BigDecimal mult = netDisc.divide(baseBefore, 5, RoundingMode.HALF_UP);
                Element allowance = el(doc, CAC_NS, "cac:AllowanceCharge");
                appendCbc(doc, allowance, "ChargeIndicator", "false");
                appendCbc(doc, allowance, "AllowanceChargeReasonCode", "00");
                appendCbc(doc, allowance, "MultiplierFactorNumeric", mult.toPlainString());
                Element aAmt = appendCbc(doc, allowance, "Amount", netDisc.toPlainString());
                aAmt.setAttribute("currencyID", inv.getCurrencyCode());
                Element bAmt = appendCbc(doc, allowance, "BaseAmount", baseBefore.toPlainString());
                bAmt.setAttribute("currencyID", inv.getCurrencyCode());
                invLine.appendChild(allowance);
            }
        }

        // Impuestos de línea
        Element lineTax = el(doc, CAC_NS, "cac:TaxTotal");
        Element lTaxAmt = appendCbc(doc, lineTax, "TaxAmount", line.getIgvAmount().toPlainString());
        lTaxAmt.setAttribute("currencyID", inv.getCurrencyCode());

        Element lSub = el(doc, CAC_NS, "cac:TaxSubtotal");
        Element lTaxable = appendCbc(doc, lSub, "TaxableAmount", line.getLineExtensionAmount().toPlainString());
        lTaxable.setAttribute("currencyID", inv.getCurrencyCode());
        Element lSubAmt = appendCbc(doc, lSub, "TaxAmount", line.getIgvAmount().toPlainString());
        lSubAmt.setAttribute("currencyID", inv.getCurrencyCode());

        Element lCat = el(doc, CAC_NS, "cac:TaxCategory");
        appendCbc(doc, lCat, "Percent", inv.getIgvRate().toPlainString());
        Element exReason = appendCbc(doc, lCat, "TaxExemptionReasonCode", line.getTaxAffectionCode());
        exReason.setAttribute("listAgencyName", "PE:SUNAT");
        exReason.setAttribute("listName", "Afectacion del IGV");
        exReason.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo07");

        Element lScheme = el(doc, CAC_NS, "cac:TaxScheme");
        appendCbc(doc, lScheme, "ID", "1000");
        appendCbc(doc, lScheme, "Name", "IGV");
        appendCbc(doc, lScheme, "TaxTypeCode", "VAT");
        lCat.appendChild(lScheme);
        lSub.appendChild(lCat);
        lineTax.appendChild(lSub);
        invLine.appendChild(lineTax);

        // Item
        Element item = el(doc, CAC_NS, "cac:Item");
        item.appendChild(cdataCbc(doc, "Description", line.getDescription()));
        Element sellerItemId = el(doc, CAC_NS, "cac:SellersItemIdentification");
        appendCbc(doc, sellerItemId, "ID", line.getSku());
        item.appendChild(sellerItemId);
        invLine.appendChild(item);

        // Price (Valor unitario sin IGV)
        Element price = el(doc, CAC_NS, "cac:Price");
        BigDecimal netUnitValue = line.getLineExtensionAmount()
                .divide(line.getQuantity(), 6, RoundingMode.HALF_UP);
        Element unitVal = appendCbc(doc, price, "PriceAmount", netUnitValue.toPlainString());
        unitVal.setAttribute("currencyID", inv.getCurrencyCode());
        invLine.appendChild(price);

        root.appendChild(invLine);
    }

    private Element el(Document doc, String ns, String qName) {
        return doc.createElementNS(ns, qName);
    }

    private Element appendCbc(Document doc, Element parent, String localName, String value) {
        Element e = doc.createElementNS(CBC_NS, "cbc:" + localName);
        e.setTextContent(value);
        parent.appendChild(e);
        return e;
    }

    private Element cdataCbc(Document doc, String localName, String value) {
        Element e = doc.createElementNS(CBC_NS, "cbc:" + localName);
        e.appendChild(doc.createCDATASection(value != null ? value : ""));
        return e;
    }
}
