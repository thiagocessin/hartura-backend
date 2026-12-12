package com.hartura.suggestion;

public class SuggestionNaoEncontradaException extends RuntimeException {

    public SuggestionNaoEncontradaException(String id) {
        super("Sugestão não encontrada: " + id);
    }
}