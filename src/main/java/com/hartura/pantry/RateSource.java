package com.hartura.pantry;

/**
 * Origem da taxa de consumo de um item da despensa.
 *
 * A ordem abaixo é a de confiança: MEDIDO vale mais que COMPRA, que vale mais
 * que PADRAO. Quando mais de uma fonte está disponível, a de cima vence.
 */
public enum RateSource {

    /** Calculada a partir de duas ou mais confirmações de quantidade do usuário. */
    MEDIDO,

    /**
     * Derivada do intervalo médio entre compras registradas, com 3 ou mais
     * ocorrências.
     */
    COMPRA,

    /**
     * Estimativa inicial da tabela por nome do item, antes de existir dado real.
     */
    PADRAO
}