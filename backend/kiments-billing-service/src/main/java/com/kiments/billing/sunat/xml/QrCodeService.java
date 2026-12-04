package com.kiments.billing.sunat.xml;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.kiments.billing.invoice.Invoice;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.util.Map;

/**
 * Generador de código QR según Anexo N° 6 de SUNAT:
 * RUC|TIPO_DOC|SERIE|NUMERO|IGV|TOTAL|FECHA_EMISION|TIPO_DOC_CLI|NUM_DOC_CLI|DIGEST_VALUE|SIGNATURE_VALUE
 */
@Component
public class QrCodeService {

    public String buildQrPayload(Invoice invoice) {
        String customerDocNum = invoice.getCustomerDocNumber() != null ? invoice.getCustomerDocNumber() : "";
        String digest = invoice.getXmlDigestValue() != null ? invoice.getXmlDigestValue() : "";
        String sig = invoice.getXmlSignatureValue() != null ? invoice.getXmlSignatureValue() : "";

        return String.join("|",
                invoice.getIssuerRuc(),
                invoice.getSunatDocTypeCode(),
                invoice.getSeriesCode(),
                String.valueOf(invoice.getCorrelativeNumber()),
                invoice.getIgvAmount().toPlainString(),
                invoice.getTotalAmount().toPlainString(),
                invoice.getIssueDate().toString(),
                invoice.getCustomerDocTypeCode(),
                customerDocNum,
                digest,
                sig
        );
    }

    public byte[] renderQrPng(String payload, int sizePx) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            Map<EncodeHintType, Object> hints = Map.of(
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.Q,
                    EncodeHintType.MARGIN, 1,
                    EncodeHintType.CHARACTER_SET, "UTF-8"
            );
            BitMatrix matrix = writer.encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo generar la imagen QR fiscal", ex);
        }
    }
}
