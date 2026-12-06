package com.hartura.pantry;

import static com.hartura.pantry.PantryStatus.CRITICAL;
import static com.hartura.pantry.PantryStatus.LOW;
import static com.hartura.pantry.PantryStatus.OK;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/**
 * Verifica os limites de classificação do estoque. Com mínimo 4, o limite
 * confortável é 4 × 1,5 = 6; estar exatamente nesse limite ainda é LOW.
 */
class PantryStatusCalculatorTest {

    private static final BigDecimal MIN = new BigDecimal("4");

    @Test
    void acimaDeUmEDeMeioDoMinimoIsOk() {
        // 6,1 > 6, portanto o estoque está acima do limite confortável.
        assertEquals(OK, PantryStatusCalculator.of(new BigDecimal("6.1"), MIN));
    }

    @Test
    void exatamenteUmE1MeioDoMinimoIsLow() {
        // 6 é igual ao limite confortável, mas maior que o mínimo 4.
        assertEquals(LOW, PantryStatusCalculator.of(new BigDecimal("6"), MIN));
    }

    @Test
    void exatamenteOMinimoIsCritical() {
        // 4 é igual ao mínimo; somente valores acima dele deixam de ser críticos.
        assertEquals(CRITICAL, PantryStatusCalculator.of(new BigDecimal("4"), MIN));
    }

    @Test
    void zeroSemMinimoIsCritical() {
        // Com mínimo zero, uma quantidade zero continua crítica.
        assertEquals(CRITICAL, PantryStatusCalculator.of(BigDecimal.ZERO, BigDecimal.ZERO));
    }

    @Test
    void comMinimoZeroQualquerQuantidadeIsOk() {
        // Com mínimo zero, a quantidade positiva 1 é considerada suficiente.
        assertEquals(OK, PantryStatusCalculator.of(BigDecimal.ONE, BigDecimal.ZERO));
    }
}