package com.hartura.common;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.hartura.auth.InvalidTokenException;
import com.hartura.list.IdempotencyConflictException; // NOVO
import com.hartura.list.ItemNaoEncontradoException;
import com.hartura.list.ListaNaoConcluivelException; // NOVO
import com.hartura.list.ListaNaoEncontradaException;
import com.hartura.list.NenhumItemCompradoException; // NOVO
import com.hartura.list.OperacaoEmAndamentoException; // NOVO
import com.hartura.pantry.PantryItemNaoEncontradoException;
import com.hartura.suggestion.SuggestionNaoEncontradaException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler({
            InvalidTokenException.class,
            ItemNaoEncontradoException.class,
            ListaNaoEncontradaException.class,
            PantryItemNaoEncontradoException.class,
            SuggestionNaoEncontradaException.class
    })
    public ResponseEntity<Map<String, Object>> naoEncontrado(
            RuntimeException e) {

        return corpo(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> invalido(
            IllegalArgumentException e) {

        return corpo(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** NOVO: sem itens marcados, a finalização é uma requisição inválida. */
    @ExceptionHandler(NenhumItemCompradoException.class)
    public ResponseEntity<Map<String, Object>> semItensComprados(
            NenhumItemCompradoException e) {

        return corpo(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> conflito(
            IllegalStateException e) {

        return corpo(HttpStatus.CONFLICT, e.getMessage());
    }

    /**
     * NOVO: a lista já foi finalizada (ou não está mais ACTIVE). Conflito de
     * estado.
     */
    @ExceptionHandler(ListaNaoConcluivelException.class)
    public ResponseEntity<Map<String, Object>> listaNaoConcluivel(
            ListaNaoConcluivelException e) {

        return corpo(HttpStatus.CONFLICT, e.getMessage());
    }

    /** NOVO: a finalização já está em processamento em outra requisição. */
    @ExceptionHandler(OperacaoEmAndamentoException.class)
    public ResponseEntity<Map<String, Object>> operacaoEmAndamento(
            OperacaoEmAndamentoException e) {

        return corpo(HttpStatus.CONFLICT, e.getMessage());
    }

    /** NOVO: a mesma Idempotency-Key foi usada em outra lista ou em outra casa. */
    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<Map<String, Object>> idempotenciaConflito(
            IdempotencyConflictException e) {

        return corpo(HttpStatus.CONFLICT, e.getMessage());
    }

    /**
     * A lista foi alterada por outra pessoa entre a leitura e a gravação.
     * Devolve 409 com uma mensagem fixa, para o front recarregar a lista e tentar
     * de novo.
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Map<String, Object>> alteradoPorOutro(
            OptimisticLockingFailureException e) {

        return corpo(HttpStatus.CONFLICT,
                "Esta lista foi alterada por outra pessoa. Atualize a tela e tente novamente.");
    }

    private ResponseEntity<Map<String, Object>> corpo(
            HttpStatus status,
            String mensagem) {

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.value());
        body.put(
                "erro",
                mensagem != null
                        ? mensagem
                        : status.getReasonPhrase());
        body.put("timestamp", Instant.now().toString());

        return ResponseEntity.status(status).body(body);
    }
}