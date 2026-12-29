package com.hartura.notafiscal;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Registro de um cupom já aplicado ao estoque.
 *
 * O {@code _id} é a casa mais a chave de acesso. Isso resolve idempotência sem
 * tabela auxiliar: a segunda tentativa com a mesma nota bate na chave primária
 * e não soma de novo — o risco real aqui, porque a pessoa lê o cupom, aplica,
 * e às vezes lê de novo achando que falhou.
 *
 * {@code householdId} é a dimensão de isolamento, não chave de negócio: a
 * mesma nota pode ter sido aplicada em outra casa (duas pessoas dividindo o
 * mesmo cupom), e a chave sozinha impediria isso indevidamente.
 */
@Document("notas_aplicadas")
@CompoundIndex(name = "household_chave", def = "{'householdId': 1, 'chave': 1}")
public record NotaAplicada(
        @Id String id,
        String chave,
        String householdId,
        String userId,
        String emitente,
        int itensAplicados,
        int itensIgnorados,
        Instant aplicadaEm) {
}
