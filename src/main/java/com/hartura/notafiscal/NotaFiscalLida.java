package com.hartura.notafiscal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * O cupom como ele chegou do provedor, já normalizado.
 *
 * É o contrato entre "de onde vieram os dados" e "o que o app faz com eles".
 * Hoje existem dois produtores (FiscalAPI e o simulador de homologação) e os
 * dois devolvem exatamente isto, então o serviço não sabe de qual veio.
 *
 * {@code cancelada} importa: nota cancelada não deve virar estoque. O provedor
 * cobra por ela (é nota encontrada), então ela chega aqui e é barrada antes de
 * qualquer escrita.
 */
public record NotaFiscalLida(
        ChaveAcesso chave,
        String emitente,
        String cnpjEmitente,
        Instant emitidaEm,
        BigDecimal valorTotal,
        boolean cancelada,
        boolean homologacao,
        List<ItemNota> itens) {

    public NotaFiscalLida {
        itens = itens == null ? List.of() : List.copyOf(itens);
    }
}
