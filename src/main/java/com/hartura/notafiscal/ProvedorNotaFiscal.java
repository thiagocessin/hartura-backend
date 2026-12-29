package com.hartura.notafiscal;

/**
 * Fonte dos dados de um cupom a partir da chave de acesso.
 *
 * Existe como interface porque a leitura depende de um fornecedor pago e o
 * projeto precisa funcionar sem ele: {@link FiscalApiProvedor} fala com a
 * FiscalAPI (com chave de homologação não cobra nada) e
 * {@link SimuladorProvedor} devolve um cupom fictício determinístico, para
 * desenvolvimento e testes de tela.
 *
 * O serviço escolhe o provedor pelo {@code hartura.notafiscal.provedor}.
 */
public interface ProvedorNotaFiscal {

    /**
     * @throws NotaNaoEncontradaException quando a SEFAZ não tem essa nota
     * @throws NotaIndisponivelException  quando o provedor ou a SEFAZ falhou
     */
    NotaFiscalLida consultar(ChaveAcesso chave);
}
