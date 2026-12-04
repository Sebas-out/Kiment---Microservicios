package com.kiments.billing.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Utilidades tributarias y de redondeo con BigDecimal para moneda nacional PEN.
 */
public final class MoneyCalculator {

    public static final int MONEY_SCALE = 2;
    public static final int UNIT_VALUE_SCALE = 6;
    public static final BigDecimal HUNDRED = new BigDecimal("100");
    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(MONEY_SCALE, RoundingMode.HALF_UP);

    private MoneyCalculator() {}

    public static BigDecimal scale2(BigDecimal value) {
        if (value == null) {
            return ZERO;
        }
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    public static BigDecimal scale6(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(UNIT_VALUE_SCALE, RoundingMode.HALF_UP);
        }
        return value.setScale(UNIT_VALUE_SCALE, RoundingMode.HALF_UP);
    }

    public static BigDecimal igvFactor(BigDecimal igvRatePercent) {
        return BigDecimal.ONE.add(igvRatePercent.divide(HUNDRED, 6, RoundingMode.HALF_UP));
    }

    /**
     * Convierte un monto total en soles a leyenda oficial SUNAT (Catálogo 52, código 1000).
     */
    public static String amountInWordsPen(BigDecimal amount) {
        BigDecimal scaled = scale2(amount);
        long integerPart = scaled.longValue();
        int cents = scaled.remainder(BigDecimal.ONE).movePointRight(2).abs().intValue();
        String words = integerToSpanish(integerPart);
        return String.format("SON %s CON %02d/100 SOLES", words, cents);
    }

    private static final String[] UNITS = {
            "", "UN", "DOS", "TRES", "CUATRO", "CINCO", "SEIS", "SIETE", "OCHO", "NUEVE",
            "DIEZ", "ONCE", "DOCE", "TRECE", "CATORCE", "QUINCE", "DIECISEIS", "DIECISIETE", "DIECIOCHO", "DIECINUEVE",
            "VEINTE", "VEINTIUN", "VEINTIDOS", "VEINTITRES", "VEINTICUATRO", "VEINTICINCO",
            "VEINTISEIS", "VEINTISIETE", "VEINTIOCHO", "VEINTINUEVE"
    };

    private static final String[] TENS = {
            "", "", "", "TREINTA", "CUARENTA", "CINCUENTA", "SESENTA", "SETENTA", "OCHENTA", "NOVENTA"
    };

    private static final String[] HUNDREDS = {
            "", "CIENTO", "DOSCIENTOS", "TRESCIENTOS", "CUATROCIENTOS", "QUINIENTOS",
            "SEISCIENTOS", "SETECIENTOS", "OCHOCIENTOS", "NOVECIENTOS"
    };

    private static String integerToSpanish(long n) {
        if (n == 0) {
            return "CERO";
        }
        if (n < 0) {
            return "MENOS " + integerToSpanish(-n);
        }
        if (n >= 1_000_000) {
            long millions = n / 1_000_000;
            long rest = n % 1_000_000;
            String prefix = millions == 1 ? "UN MILLON" : integerToSpanish(millions) + " MILLONES";
            return rest == 0 ? prefix : prefix + " " + integerToSpanish(rest);
        }
        if (n >= 1_000) {
            long thousands = n / 1_000;
            long rest = n % 1_000;
            String prefix = thousands == 1 ? "MIL" : integerToSpanish(thousands) + " MIL";
            return rest == 0 ? prefix : prefix + " " + integerToSpanish(rest);
        }
        if (n == 100) {
            return "CIEN";
        }
        if (n >= 100) {
            int h = (int) (n / 100);
            long rest = n % 100;
            return rest == 0 ? HUNDREDS[h] : HUNDREDS[h] + " " + integerToSpanish(rest);
        }
        if (n < 30) {
            return UNITS[(int) n];
        }
        int t = (int) (n / 10);
        int u = (int) (n % 10);
        return u == 0 ? TENS[t] : TENS[t] + " Y " + UNITS[u];
    }
}
