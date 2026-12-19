package com.hartura.pantry;

import static com.hartura.pantry.PantryStatus.CRITICAL;
import static com.hartura.pantry.PantryStatus.OK;
import static com.hartura.pantry.PantryStatus.SUFFICIENT;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/**
 * Verifica os limites de classificação do estoque.
 *
 * Com mínimo 4, o limite confortável é 4 × 1,5 = 6:
 *
 * acima de 6 -> OK
 * de 4 até 6 -> SUFFICIENT
 * abaixo de 4 -> CRITICAL
 *
 * ALTERADO: este arquivo era a única coisa que impedia o build de fechar. Ele
 * ainda testava a régua antiga, em que "igual ao mínimo" era CRITICAL e a faixa
 * acima do mínimo era LOW. Com a calculadora já atualizada, esses dois casos
 * falhavam, o `mvnw package` abortava e o artefato em execução continuava sendo
 * o anterior. Era essa a origem do erro ao filtrar por "Suficiente": o enum
 * antigo não aceita esse valor como query param, então a requisição voltava
 * 400.
 */
class PantryStatusCalculatorTest {

    private static final BigDecimal MIN = new BigDecimal("4");

    @Test
    void acimaDeUmEDeMeioDoMinimoIsOk() {
        // 6,1 > 6, portanto o estoque está acima do limite confortável.
        assertEquals(OK, PantryStatusCalculator.of(new BigDecimal("6.1"), MIN));
    }

    /*
     * ALTERADO: era exatamenteUmE1MeioDoMinimoIsLow, esperando LOW com 6.
     * Com a régua nova, 6 não passa de 6, então cai na faixa SUFFICIENT.
     */
    @Test
    void exatamenteUmE1MeioDoMinimoIsSufficient() {
        // 6 é igual ao limite confortável e maior que o mínimo 4.
        assertEquals(SUFFICIENT, PantryStatusCalculator.of(new BigDecimal("6"), MIN));
    }

    /*
     * ALTERADO: era exatamenteOMinimoIsCritical. Este é o caso do Arroz com
     * 2 kg e mínimo 2 kg que apareceu na tela. Ter o mínimo significa reserva
     * intacta, não reserva furada — o crítico começa ABAIXO do mínimo.
     */
    @Test
    void exatamenteOMinimoIsSufficient() {
        assertEquals(SUFFICIENT, PantryStatusCalculator.of(new BigDecimal("4"), MIN));
    }

    /*
     * NOVO: o caso que faltava. Sem ele, ninguém garante que o crítico ainda
     * existe — a alteração poderia ter empurrado a fronteira para o lado errado
     * sem nenhum teste reclamar.
     */
    @Test
    void abaixoDoMinimoIsCritical() {
        // 3,9 está abaixo de 4: reserva furada.
        assertEquals(CRITICAL, PantryStatusCalculator.of(new BigDecimal("3.9"), MIN));
    }

    /*
     * NOVO: quantidade zero com mínimo positivo é o caso mais grave e o mais
     * comum — item que acabou e ainda não foi reposto.
     */
    @Test
    void zeroComMinimoPositivoIsCritical() {
        assertEquals(CRITICAL, PantryStatusCalculator.of(BigDecimal.ZERO, MIN));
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