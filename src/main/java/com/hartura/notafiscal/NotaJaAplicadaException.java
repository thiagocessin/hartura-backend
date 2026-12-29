package com.hartura.notafiscal;

/**
 * A nota já foi aplicada ao estoque desta casa.
 *
 * Tem exceção própria em vez de ser uma {@link NotaFiscalException} genérica
 * com mensagem diferente: o front precisa distinguir 409 (estado esperado, e a
 * tela deve dizer "já aplicada") de 422 (nota cancelada, item inválido), e
 * decidir isso pelo status HTTP — nunca por texto de mensagem, que muda com
 * tradução e revisão.
 */
public class NotaJaAplicadaException extends RuntimeException {

    public NotaJaAplicadaException(String mensagem) {
        super(mensagem);
    }
}
