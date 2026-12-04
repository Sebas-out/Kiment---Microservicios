package com.kiments.billing.invoice;

import com.kiments.billing.series.FiscalDocumentType;

public enum InvoiceType {
    FACTURA("01", FiscalDocumentType.FACTURA),
    BOLETA("03", FiscalDocumentType.BOLETA);

    private final String sunatCode;
    private final FiscalDocumentType seriesDocType;

    InvoiceType(String sunatCode, FiscalDocumentType seriesDocType) {
        this.sunatCode = sunatCode;
        this.seriesDocType = seriesDocType;
    }

    public String getSunatCode() {
        return sunatCode;
    }

    public FiscalDocumentType getSeriesDocType() {
        return seriesDocType;
    }
}
