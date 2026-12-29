package com.hartura.notafiscal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.stereotype.Component;

/**
 * Cupom fictício, determinístico, para desenvolver e testar sem conta na
 * FiscalAPI.
 *
 * O propósito é um só: permitir que a tela inteira seja percorrida — leitura,
 * escolha dos itens, aplicação no estoque — sem custo e sem depender de um
 * cupom de papel. Os itens são fixos de propósito: com dados que mudam a cada
 * chamada, nenhum teste de tela se sustenta.
 *
 * Os nomes foram escolhidos para exercitar os casos reais da conferência:
 * item que já existe no estoque, item novo, item de limpeza e item que costuma
 * estar na lista de compras.
 */
@Component
public class SimuladorProvedor implements ProvedorNotaFiscal {

    private static final String CNPJ = "99999999000191";
    private static final String EMITENTE = "MERCADO DE HOMOLOGACAO LTDA";

    @Override
    public NotaFiscalLida consultar(ChaveAcesso chave) {
        /*
         * Aceita qualquer chave válida. Uma chave específica poderia servir de
         * "cenário", mas hoje não há cenário diferente de cupom normal; quando
         * houver (cancelada, vazia), entra aqui por sufixo da chave.
         */
        List<ItemNota> itens = List.of(
                item("HOMOLOG-1", "CAFÉ TORRADO E MOÍDO 500G", "1.0000", "UN", "18.90", "18.90", "7896006712341"),
                item("HOMOLOG-2", "LEITE INTEGRAL 1L", "2.0000", "UN", "5.90", "11.80", "7891000312345"),
                item("HOMOLOG-3", "BANANA PRATA KG", "1.2000", "KG", "7.99", "9.59", null),
                item("HOMOLOG-4", "DETERGENTE 500ML", "3.0000", "UN", "2.49", "7.47", "7891024131234"),
                item("HOMOLOG-5", "PAO DE FORMA INTEGRAL", "1.0000", "UN", "9.49", "9.49", "7896036001234"),
                item("HOMOLOG-6", "PEITO DE FRANGO KG", "1.5000", "KG", "21.90", "32.85", null),
                item("HOMOLOG-7", "ARROZ TIPO 1 5KG", "1.0000", "UN", "28.90", "28.90", "7891910001234"),
                item("HOMOLOG-8", "SABAO EM PO 1KG", "1.0000", "UN", "14.90", "14.90", "7891024112345"),
                item("HOMOLOG-9", "OVOS BRANCOS DUZIA", "1.0000", "UN", "12.50", "12.50", "7891000222333"),
                item("HOMOLOG-10", "TOMATE KG", "0.8000", "KG", "8.90", "7.12", null));

        BigDecimal total = itens.stream()
                .map(ItemNota::valorTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new NotaFiscalLida(
                chave,
                EMITENTE,
                CNPJ,
                Instant.now().truncatedTo(ChronoUnit.MINUTES),
                total,
                false,
                true,
                itens);
    }

    private static ItemNota item(String codigo, String descricao, String quantidade, String unidade,
            String unitario, String total, String barras) {
        return new ItemNota(
                codigo,
                descricao,
                new BigDecimal(quantidade),
                unidade,
                new BigDecimal(unitario),
                new BigDecimal(total),
                barras,
                null);
    }
}
