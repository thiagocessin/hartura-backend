package com.hartura.notafiscal;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Erros da leitura de nota.
 *
 * Separado do GlobalExceptionHandler porque os códigos HTTP aqui têm
 * significado de negócio, não de falha técnica:
 *
 * 400 chave ou texto de QR inválido      — o usuário corrige
 * 404 nota não encontrada na SEFAZ       — a nota pode não ter sido transmitida
 * 409 esta nota já foi aplicada          — não é erro, é o estado esperado
 * 422 nota cancelada                     — chegou, mas não pode ir ao estoque
 * 503 provedor/SEFAZ indisponível        — tentar de novo depois
 */
@RestControllerAdvice
public class NotaFiscalExceptionHandler {

    @ExceptionHandler(ChaveInvalidaException.class)
    public ResponseEntity<Map<String, Object>> chaveInvalida(ChaveInvalidaException e) {
        return corpo(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(NotaNaoEncontradaException.class)
    public ResponseEntity<Map<String, Object>> naoEncontrada(NotaNaoEncontradaException e) {
        return corpo(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(NotaFiscalException.class)
    public ResponseEntity<Map<String, Object>> recusa(NotaFiscalException e) {
        /*
         * Duplicidade é 409; cancelada e itens vazios são 422. A distinção vai
         * pela exceção específica que o serviço lança, não pelo texto.
         */
        return corpo(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
    }

    @ExceptionHandler(NotaJaAplicadaException.class)
    public ResponseEntity<Map<String, Object>> jaAplicada(NotaJaAplicadaException e) {
        return corpo(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(NotaIndisponivelException.class)
    public ResponseEntity<Map<String, Object>> indisponivel(NotaIndisponivelException e) {
        return corpo(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    private ResponseEntity<Map<String, Object>> corpo(HttpStatus status, String mensagem) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.value());
        body.put("erro", mensagem != null ? mensagem : status.getReasonPhrase());
        body.put("timestamp", Instant.now().toString());
        return ResponseEntity.status(status).body(body);
    }
}
