package com.kiments.billing.invoice;

/**
 * Mapeo oficial al Catálogo N° 06 de SUNAT (Tipos de documento de identidad).
 */
public enum CustomerDocType {
    RUC("6"),
    DNI("1"),
    CE("4"),
    PASAPORTE("7"),
    SIN_DOCUMENTO("0");

    private final String sunatCatalog06Code;

    CustomerDocType(String sunatCatalog06Code) {
        this.sunatCatalog06Code = sunatCatalog06Code;
    }

    public String getSunatCatalog06Code() {
        return sunatCatalog06Code;
    }
}
