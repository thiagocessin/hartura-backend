package com.hartura.notafiscal;

/** Chave de acesso ausente, malformada ou de outro modelo de documento. */
public class ChaveInvalidaException extends RuntimeException {

    public ChaveInvalidaException(String mensagem) {
        super(mensagem);
    }
}
