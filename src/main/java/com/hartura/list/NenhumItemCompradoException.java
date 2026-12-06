package com.hartura.list;

public class NenhumItemCompradoException extends RuntimeException {

    public NenhumItemCompradoException() {
        super("Marque ao menos um item como comprado antes de finalizar");
    }
}