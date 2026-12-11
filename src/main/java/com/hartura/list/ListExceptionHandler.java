package com.hartura.list;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.hartura.pantry.PantryItemNaoEncontradoException;

@RestControllerAdvice
public class ListExceptionHandler {

    @ExceptionHandler({ ListaNaoEncontradaException.class, ItemNaoEncontradoException.class })
    public ResponseEntity<Map<String, String>> naoEncontrado(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("erro", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalido(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("erro", e.getMessage()));
    }

    @ExceptionHandler({ ListaNaoConcluivelException.class, OperacaoEmAndamentoException.class,
            IdempotencyConflictException.class })
    public ResponseEntity<Map<String, String>> conflito(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("erro", e.getMessage()));
    }

    @ExceptionHandler(NenhumItemCompradoException.class)
    public ResponseEntity<Map<String, String>> semItens(NenhumItemCompradoException e) {
        return ResponseEntity.badRequest().body(Map.of("erro", e.getMessage()));
    }

    @ExceptionHandler(PantryItemNaoEncontradoException.class)
    public ResponseEntity<Map<String, String>> despensa(PantryItemNaoEncontradoException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("erro", e.getMessage()));
    }
}