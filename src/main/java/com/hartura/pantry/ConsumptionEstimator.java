package com.hartura.pantry;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/**
 * Calcula quanto do item já foi consumido desde a última confirmação.
 *
 * Não grava nada e não conhece repositório: recebe o item e o instante, devolve
 * números. Quem persiste é o serviço, na Fase 3.
 *
 * A regra central: quantity é a última quantidade AFIRMADA por alguém e nunca é
 * alterada aqui. Só a estimativa envelhece.
 */
public final class ConsumptionEstimator {

    /**
     * Depois deste número de dias sem confirmação o cálculo para de decair.
     * Sem o teto, um item esquecido há seis meses ficaria "acabado" para sempre
     * e a estimativa viraria ficção.
     */
    public static final int JANELA_MAXIMA_DIAS = 60;

    private static final BigDecimal SEGUNDOS_POR_DIA = BigDecimal.valueOf(86_400);
    private static final int ESCALA_DIAS = 4;

    private ConsumptionEstimator() {
    }

    /**
     * Quantidade restante estimada. Sem taxa conhecida devolve a própria
     * quantidade — melhor mostrar o último valor afirmado do que inventar queda.
     */
    public static BigDecimal estimar(PantryItem item, Instant agora) {
        BigDecimal quantidade = item.getQuantity() != null ? item.getQuantity() : BigDecimal.ZERO;
        BigDecimal taxa = item.getConsumptionRate();

        if (taxa == null || taxa.signum() <= 0 || item.getConfirmedAt() == null) {
            return quantidade;
        }

        BigDecimal consumido = taxa.multiply(diasDeDecaimento(item.getConfirmedAt(), agora));
        BigDecimal estimativa = quantidade.subtract(consumido);

        return estimativa.signum() < 0 ? BigDecimal.ZERO : estimativa;
    }

    /**
     * Dias corridos desde a confirmação, limitados a JANELA_MAXIMA_DIAS.
     * Confirmação no futuro (relógio adiantado) conta como zero, nunca negativo.
     */
    public static BigDecimal diasDeDecaimento(Instant confirmadoEm, Instant agora) {
        if (confirmadoEm == null || agora == null) {
            return BigDecimal.ZERO;
        }

        long segundos = Duration.between(confirmadoEm, agora).getSeconds();

        if (segundos <= 0) {
            return BigDecimal.ZERO;
        }

        BigDecimal dias = BigDecimal.valueOf(segundos)
                .divide(SEGUNDOS_POR_DIA, ESCALA_DIAS, RoundingMode.DOWN);

        BigDecimal teto = BigDecimal.valueOf(JANELA_MAXIMA_DIAS);

        return dias.compareTo(teto) > 0 ? teto : dias;
    }

    /**
     * Dias até o item chegar no mínimo — que é o "acaba" para quem usa o app.
     * null quando não há taxa: sem ela não existe previsão honesta.
     */
    public static BigDecimal diasRestantes(PantryItem item, Instant agora) {
        BigDecimal taxa = item.getConsumptionRate();

        if (taxa == null || taxa.signum() <= 0) {
            return null;
        }

        BigDecimal minimo = item.getMinQuantity() != null ? item.getMinQuantity() : BigDecimal.ZERO;
        BigDecimal folga = estimar(item, agora).subtract(minimo);

        if (folga.signum() <= 0) {
            return BigDecimal.ZERO;
        }

        return folga.divide(taxa, 1, RoundingMode.HALF_UP);
    }

    /**
     * Status aplicado à estimativa, com a mesma régua que já existe.
     * Não há uma segunda regra de status no sistema: é o PantryStatusCalculator.
     */
    public static PantryStatus status(PantryItem item, Instant agora) {
        BigDecimal minimo = item.getMinQuantity() != null ? item.getMinQuantity() : BigDecimal.ZERO;

        return PantryStatusCalculator.of(estimar(item, agora), minimo);
    }
}