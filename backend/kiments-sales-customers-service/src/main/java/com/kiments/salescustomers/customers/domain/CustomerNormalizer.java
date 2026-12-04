package com.kiments.salescustomers.customers.domain;

import java.util.Locale;

/**
 * Utilidades deterministas de normalización y ordenación natural para clientes.
 */
public final class CustomerNormalizer {

    private CustomerNormalizer() {}

    /**
     * Normaliza un número telefónico a dígitos puros.
     * Si corresponde a formato móvil peruano con prefijo +51 / 51 (11 dígitos iniciando en 519),
     * lo unifica al formato local de 9 dígitos para evitar falsos no-duplicados (+51 940171614 vs 940171614).
     */
    public static String normalizePhone(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            return null;
        }
        if (digits.length() == 11 && digits.startsWith("519")) {
            return digits.substring(2);
        }
        return digits;
    }

    /**
     * Normaliza el número de documento según el tipo.
     * Para SIN_DOCUMENTO o cadenas vacías retorna null.
     */
    public static String normalizeDocumentNumber(DocumentType type, String raw) {
        if (type == null || type == DocumentType.SIN_DOCUMENTO || raw == null) {
            return null;
        }
        String compact = raw.trim().replaceAll("\\s+", "");
        if (compact.isEmpty()) {
            return null;
        }
        return compact.toUpperCase(Locale.ROOT);
    }

    public static String cleanOptionalText(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Implementación Java equivalente a la función SQL sales.customer_natural_sort_key(TEXT).
     * Útil tanto para pruebas aisladas con H2 (vía ALIAS) como para validaciones unitarias.
     */
    public static String naturalSortKey(String input) {
        if (input == null) {
            return "";
        }
        String cleaned = input.trim().toLowerCase(Locale.ROOT);
        StringBuilder numBuf = new StringBuilder();
        StringBuilder out = new StringBuilder(cleaned.length() * 3);

        for (int i = 0; i < cleaned.length(); i++) {
            char ch = cleaned.charAt(i);
            if (ch >= '0' && ch <= '9') {
                numBuf.append(ch);
            } else {
                flushNumber(numBuf, out);
                out.append(mapSpanishChar(ch));
            }
        }
        flushNumber(numBuf, out);
        return out.toString();
    }

    private static void flushNumber(StringBuilder numBuf, StringBuilder out) {
        if (numBuf.isEmpty()) {
            return;
        }
        out.append('1');
        if (numBuf.length() <= 20) {
            out.append("0".repeat(20 - numBuf.length())).append(numBuf);
        } else {
            out.append("9".repeat(20)).append(numBuf);
        }
        numBuf.setLength(0);
    }

    private static String mapSpanishChar(char ch) {
        return switch (ch) {
            case 'a', 'á', 'à', 'ä', 'â', 'ã' -> "201";
            case 'b' -> "202";
            case 'c' -> "203";
            case 'd' -> "204";
            case 'e', 'é', 'è', 'ë', 'ê' -> "205";
            case 'f' -> "206";
            case 'g' -> "207";
            case 'h' -> "208";
            case 'i', 'í', 'ì', 'ï', 'î' -> "209";
            case 'j' -> "210";
            case 'k' -> "211";
            case 'l' -> "212";
            case 'm' -> "213";
            case 'n' -> "214";
            case 'ñ' -> "215";
            case 'o', 'ó', 'ò', 'ö', 'ô', 'õ' -> "216";
            case 'p' -> "217";
            case 'q' -> "218";
            case 'r' -> "219";
            case 's' -> "220";
            case 't' -> "221";
            case 'u', 'ú', 'ù', 'ü', 'û' -> "222";
            case 'v' -> "223";
            case 'w' -> "224";
            case 'x' -> "225";
            case 'y' -> "226";
            case 'z' -> "227";
            case ' ' -> "000";
            case '-' -> "001";
            case '.' -> "002";
            default -> String.format("3%04x", (int) ch);
        };
    }
}
