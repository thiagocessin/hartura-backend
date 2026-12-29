package com.hartura.notafiscal;

/** A SEFAZ não tem essa nota: chave errada, nota antiga demais ou ainda não transmitida. */
public class NotaNaoEncontradaException extends RuntimeException {

    public NotaNaoEncontradaException(String mensagem) {
        super(mensagem);
    }
}
