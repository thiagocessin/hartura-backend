package com.hartura.pantry;

import java.math.BigDecimal;

/**
 * Calcula o status de estoque a partir da quantidade atual e da quantidade
 * mínima.
 * Valores nulos são tratados como zero. Se o mínimo for positivo, o estoque é
 * OK acima de 1,5 vez o mínimo, LOW acima do mínimo até esse limite e CRITICAL
 * no mínimo ou abaixo dele. Se o mínimo for zero ou negativo, qualquer
 * quantidade
 * positiva é OK; caso contrário, é CRITICAL.
 */
public class PantryStatusCalculator {
    private static final BigDecimal FATOR_CONFORTAVEL = new BigDecimal("1.5");

    private PantryStatusCalculator() {
    }

    public static PantryStatus of(BigDecimal quantity, BigDecimal minQuantity) {
        BigDecimal qtd = quantity != null ? quantity : BigDecimal.ZERO;
        BigDecimal min = minQuantity != null ? minQuantity : BigDecimal.ZERO;

        // o minimo é zero ou negativo, qualquer quantidade positiva é OK; caso
        // contrário, é CRITICAL
        if (min.signum() <= 0) {
            return qtd.signum() > 0 ? PantryStatus.OK : PantryStatus.CRITICAL;
        }
        // o minimo é positivo, aplicar as regras de FATOR_CONFORTAVEL
        if (qtd.compareTo(min.multiply(FATOR_CONFORTAVEL)) > 0) {
            return PantryStatus.OK;
        }
        // se não for OK, verificar se é LOW ou CRITICAL
        if (qtd.compareTo(min) > 0) {
            return PantryStatus.LOW;
        }
        return PantryStatus.CRITICAL;
    }
}
