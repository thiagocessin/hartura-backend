package com.hartura.notafiscal;

import java.math.BigDecimal;

/**
 * Um item lido do cupom, antes de qualquer decisão do usuário.
 *
 * {@code codigoBarras} e {@code categoria} podem vir nulos: o código de barras
 * depende de a loja ter preenchido o campo, e a categoria é nossa, atribuída
 * depois pela lista de palavras-chave.
 */
public record ItemNota(
        String codigo,
        String descricao,
        BigDecimal quantidade,
        String unidade,
        BigDecimal valorUnitario,
        BigDecimal valorTotal,
        String codigoBarras,
        String categoria) {

    /** Cópia com a categoria preenchida (a categoria não vem da nota). */
    public ItemNota comCategoria(String novaCategoria) {
        return new ItemNota(codigo, descricao, quantidade, unidade,
                valorUnitario, valorTotal, codigoBarras, novaCategoria);
    }
}
