package com.hartura.pantry;

import java.math.BigDecimal;

/**
 * Calcula o status de estoque a partir da quantidade atual e da quantidade
 * mínima.
 *
 * Régua, com mínimo positivo:
 *
 * quantidade > 1,5 × mínimo -> OK folga confortável
 * quantidade >= mínimo -> SUFFICIENT reserva intacta
 * quantidade < mínimo -> CRITICAL reserva furada
 *
 * Com mínimo zero ou negativo, qualquer quantidade positiva é OK; zero é
 * CRITICAL.
 *
 * ALTERADO: "igual ao mínimo" era CRITICAL e virou SUFFICIENT. Ter exatamente o
 * mínimo significa que a reserva planejada está inteira — o crítico começa
 * quando ela é furada, isto é, abaixo do mínimo.
 *
 * LOW não é mais produzido. Ele cobria a faixa acima do mínimo, mas "acabando"
 * é uma afirmação sobre TEMPO, não sobre quantidade: o lugar dela é a previsão
 * de consumo ("acaba em N dias"), não a régua de estoque.
 */
public class PantryStatusCalculator {
    private static final BigDecimal FATOR_CONFORTAVEL = new BigDecimal("1.5");

    private PantryStatusCalculator() {
    }

    public static PantryStatus of(BigDecimal quantity, BigDecimal minQuantity) {
        BigDecimal qtd = quantity != null ? quantity : BigDecimal.ZERO;
        BigDecimal min = minQuantity != null ? minQuantity : BigDecimal.ZERO;

        // mínimo zero ou negativo: qualquer quantidade positiva é OK
        if (min.signum() <= 0) {
            return qtd.signum() > 0 ? PantryStatus.OK : PantryStatus.CRITICAL;
        }

        // acima de 1,5 × mínimo há folga confortável
        if (qtd.compareTo(min.multiply(FATOR_CONFORTAVEL)) > 0) {
            return PantryStatus.OK;
        }

        /*
         * >= e não >: é exatamente esta comparação que tira o "igual ao mínimo"
         * do crítico. compareTo compara valor, não escala — 2,00 e 2 são iguais,
         * então a quantidade não precisa ter a mesma escala do mínimo.
         */
        if (qtd.compareTo(min) >= 0) {
            return PantryStatus.SUFFICIENT;
        }

        return PantryStatus.CRITICAL;
    }
}