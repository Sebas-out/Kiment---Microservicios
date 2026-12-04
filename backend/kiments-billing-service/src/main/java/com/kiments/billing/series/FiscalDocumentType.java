package com.kiments.billing.series;

import com.kiments.billing.common.ApiException;
import org.springframework.http.HttpStatus;

public enum FiscalDocumentType {
    FACTURA("01", "F"),
    BOLETA("03", "B"),
    NC_FACTURA("07", "F"),
    NC_BOLETA("07", "B"),
    ND_FACTURA("08", "F"),
    ND_BOLETA("08", "B");

    private final String sunatCode;
    private final String seriesPrefix;

    FiscalDocumentType(String sunatCode, String seriesPrefix) {
        this.sunatCode = sunatCode;
        this.seriesPrefix = seriesPrefix;
    }

    public String getSunatCode() {
        return sunatCode;
    }

    public String getSeriesPrefix() {
        return seriesPrefix;
    }

    public void validateSeriesCode(String seriesCode) {
        if (seriesCode == null || !seriesCode.matches("^" + seriesPrefix + "[A-Z0-9]{3}$")) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FISCAL_SERIES_FORMAT",
                    "La serie para " + name() + " debe tener 4 caracteres alfanuméricos en mayúscula iniciando con '"
                            + seriesPrefix + "' (ejemplo: " + seriesPrefix + "001)"
            );
        }
    }
}
