package com.kiments.salescustomers.shared;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class MoneyUtils {

    public static final RoundingMode DEFAULT_ROUNDING = RoundingMode.HALF_UP;
    public static final int SCALE = 2;
    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE, DEFAULT_ROUNDING);

    private MoneyUtils() {}

    public static BigDecimal scale(BigDecimal amount) {
        if (amount == null) {
            return ZERO;
        }
        return amount.setScale(SCALE, DEFAULT_ROUNDING);
    }

    /**
     * Algoritmo de distribución proporcional de descuento con conservación exacta de céntimos (Largest Remainder Method).
     * Garantiza que la suma de los descuentos asignados a cada línea sea exactamente igual al descuento global especificado,
     * evitando pérdidas o ganancias de céntimos por redondeo independiente.
     */
    public static List<BigDecimal> distributeDiscount(BigDecimal totalDiscount, List<BigDecimal> lineSubtotals) {
        if (lineSubtotals == null || lineSubtotals.isEmpty()) {
            return Collections.emptyList();
        }

        BigDecimal scaledTotalDiscount = scale(totalDiscount);
        if (scaledTotalDiscount.compareTo(BigDecimal.ZERO) <= 0) {
            return Collections.nCopies(lineSubtotals.size(), ZERO);
        }

        BigDecimal sumSubtotals = lineSubtotals.stream()
                .map(MoneyUtils::scale)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (sumSubtotals.compareTo(BigDecimal.ZERO) <= 0) {
            return Collections.nCopies(lineSubtotals.size(), ZERO);
        }

        // Si el descuento es mayor o igual al subtotal, se descuenta el 100% de cada subtotal
        if (scaledTotalDiscount.compareTo(sumSubtotals) >= 0) {
            return lineSubtotals.stream().map(MoneyUtils::scale).toList();
        }

        long totalDiscountCents = scaledTotalDiscount.movePointRight(2).longValueExact();
        long totalSubtotalCents = sumSubtotals.movePointRight(2).longValueExact();

        record AllocationCandidate(int index, long baseCents, long remainder) {}

        List<AllocationCandidate> candidates = new ArrayList<>(lineSubtotals.size());
        long allocatedCentsSum = 0;

        for (int i = 0; i < lineSubtotals.size(); i++) {
            long lineCents = scale(lineSubtotals.get(i)).movePointRight(2).longValueExact();
            long product = totalDiscountCents * lineCents;
            long base = product / totalSubtotalCents;
            long rem = product % totalSubtotalCents;

            candidates.add(new AllocationCandidate(i, base, rem));
            allocatedCentsSum += base;
        }

        long unallocatedCents = totalDiscountCents - allocatedCentsSum;

        // Ordenar candidatos por resto descendente para repartir los céntimos sobrantes
        List<AllocationCandidate> sortedByRemainder = new ArrayList<>(candidates);
        sortedByRemainder.sort(Comparator.comparingLong(AllocationCandidate::remainder).reversed());

        long[] finalCents = new long[lineSubtotals.size()];
        for (int i = 0; i < sortedByRemainder.size(); i++) {
            AllocationCandidate candidate = sortedByRemainder.get(i);
            long extra = (i < unallocatedCents) ? 1 : 0;
            finalCents[candidate.index()] = candidate.baseCents() + extra;
        }

        List<BigDecimal> result = new ArrayList<>(lineSubtotals.size());
        for (long cents : finalCents) {
            result.add(BigDecimal.valueOf(cents, 2));
        }

        return result;
    }
}
