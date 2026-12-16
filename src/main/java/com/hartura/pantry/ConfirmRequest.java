package com.hartura.pantry;

import java.math.BigDecimal;

/**
 * Corpo do POST /api/pantry/{id}/confirm.
 *
 * Três formas de responder a mesma pergunta:
 *
 * { "tem": true } -> ainda tem, reancora a contagem
 * { "tem": false } -> acabou, quantidade vira zero
 * { "quantity": 1.5 } -> quantidade exata, melhor sinal de calibração
 *
 * suggestionId é opcional: amarra a resposta ao registro que gerou a pergunta,
 * para o histórico saber que aquela sugestão foi respondida e não ignorada.
 */
public record ConfirmRequest(

        /**
         * Boolean, nunca boolean.
         *
         * Com o primitivo, o corpo {"quantity": 1.5} chegaria com tem=false —
         * indistinguível de um "acabou" explícito, e todo ajuste de quantidade
         * zeraria o item. null aqui significa "o usuário não respondeu isso".
         */
        Boolean tem,

        /**
         * Quantidade exata informada pelo usuário. null quando a resposta é sim/não.
         */
        BigDecimal quantity,

        /** Registro de sugestão que originou a pergunta. null na confirmação avulsa. */
        String suggestionId) {
}