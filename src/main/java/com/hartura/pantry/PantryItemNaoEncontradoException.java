package com.hartura.pantry;

public class PantryItemNaoEncontradoException extends RuntimeException {

    public PantryItemNaoEncontradoException() {
        super("Item da despensa não encontrado");
    }
}