package com.hartura.notafiscal;

/** O provedor ou a SEFAZ não responderam agora. Vale tentar de novo. */
public class NotaIndisponivelException extends RuntimeException {

    public NotaIndisponivelException(String mensagem) {
        super(mensagem);
    }

    public NotaIndisponivelException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
