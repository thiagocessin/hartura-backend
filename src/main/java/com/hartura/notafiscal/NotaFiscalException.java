package com.hartura.notafiscal;

/** Recusa de negócio ao aplicar um cupom no estoque. */
public class NotaFiscalException extends RuntimeException {

    public NotaFiscalException(String mensagem) {
        super(mensagem);
    }
}
