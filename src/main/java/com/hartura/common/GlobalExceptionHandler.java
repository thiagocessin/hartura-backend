package com.hartura.common;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.hartura.auth.InvalidTokenException;
import com.hartura.list.ItemNaoEncontradoException;
import com.hartura.list.ListaNaoConcluivelException;
import com.hartura.list.ListaNaoEncontradaException;
import com.hartura.list.NenhumItemCompradoException;
import com.hartura.list.OperacaoEmAndamentoException;
import com.hartura.pantry.PantryItemNaoEncontradoException;

/**
 * Converte exceções de negócio em respostas HTTP com status correto.
 * Sem isso, a exceção cai no /error, que não leva cabeçalhos CORS,
 * e o navegador reporta status 0 em vez de 400/404/409.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler({
            InvalidTokenException.class,
            ItemNaoEncontradoException.class,
            ListaNaoConcluivelException.class,
            ListaNaoEncontradaException.class,
            NenhumItemCompradoException.class,
            OperacaoEmAndamentoException.class,
            PantryItemNaoEncontradoException.class
    })
    public ResponseEntity<Map<String, Object>> naoEncontrado(RuntimeException e) {
        return corpo(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> invalido(IllegalArgumentException e) {
        return corpo(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> conflito(IllegalStateException e) {
        return corpo(HttpStatus.CONFLICT, e.getMessage());
    }

    private ResponseEntity<Map<String, Object>> corpo(HttpStatus status, String mensagem) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.value());
        body.put("erro", mensagem != null ? mensagem : status.getReasonPhrase());
        body.put("timestamp", Instant.now().toString());
        return ResponseEntity.status(status).body(body);
    }
}