package com.kiments.salescustomers.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MoneyUtilsTest {

    @Test
    @DisplayName("Debe distribuir el descuento proporcional conservando la suma exacta de céntimos sin pérdida ni ganancia")
    void testDistributeDiscountPennyExact() {
        // Subtotal = 100.00 dividido en 3 items de 33.33, 33.33, 33.34
        // Descuento global = 10.00
        List<BigDecimal> subtotals = List.of(
                new BigDecimal("33.33"),
                new BigDecimal("33.33"),
                new BigDecimal("33.34")
        );
        BigDecimal discount = new BigDecimal("10.00");

        List<BigDecimal> allocated = MoneyUtils.distributeDiscount(discount, subtotals);

        assertEquals(3, allocated.size());

        BigDecimal sumAllocated = allocated.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(new BigDecimal("10.00"), sumAllocated, "La suma de descuentos debe ser exactamente igual a 10.00");

        // Ningún descuento individual debe ser negativo ni superior a su línea
        for (int i = 0; i < subtotals.size(); i++) {
            assertTrue(allocated.get(i).compareTo(BigDecimal.ZERO) >= 0);
            assertTrue(allocated.get(i).compareTo(subtotals.get(i)) <= 0);
        }
    }

    @Test
    @DisplayName("Debe retornar cero cuando el descuento global es cero o negativo")
    void testDistributeZeroDiscount() {
        List<BigDecimal> subtotals = List.of(new BigDecimal("50.00"), new BigDecimal("50.00"));
        List<BigDecimal> allocated = MoneyUtils.distributeDiscount(BigDecimal.ZERO, subtotals);

        assertEquals(2, allocated.size());
        assertEquals(new BigDecimal("0.00"), allocated.get(0));
        assertEquals(new BigDecimal("0.00"), allocated.get(1));
    }

    @Test
    @DisplayName("Debe asignar 100% de descuento a cada línea si el descuento supera el subtotal total")
    void testDiscountExceedsSubtotal() {
        List<BigDecimal> subtotals = List.of(new BigDecimal("20.00"), new BigDecimal("30.00"));
        List<BigDecimal> allocated = MoneyUtils.distributeDiscount(new BigDecimal("100.00"), subtotals);

        assertEquals(2, allocated.size());
        assertEquals(new BigDecimal("20.00"), allocated.get(0));
        assertEquals(new BigDecimal("30.00"), allocated.get(1));
    }
}
