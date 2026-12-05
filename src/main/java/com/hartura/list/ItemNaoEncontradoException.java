package com.hartura.list;

public class ItemNaoEncontradoException extends RuntimeException {

    public ItemNaoEncontradoException(String id) {
        super("Item não encontrado");
    }
}
