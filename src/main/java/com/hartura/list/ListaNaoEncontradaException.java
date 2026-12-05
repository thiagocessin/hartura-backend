package com.hartura.list;

public class ListaNaoEncontradaException extends RuntimeException {

    public ListaNaoEncontradaException(String id) {
        super("Lista não encontrada");
    }
}