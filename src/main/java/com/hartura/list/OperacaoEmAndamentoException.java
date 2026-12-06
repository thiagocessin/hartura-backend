package com.hartura.list;

public class OperacaoEmAndamentoException extends RuntimeException {

    public OperacaoEmAndamentoException() {
        super("Esta finalização já está em processamento. Aguarde alguns segundos");
    }
}