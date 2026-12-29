package com.hartura.notafiscal;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hartura.auth.User;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Leitura de cupom fiscal (NFC-e) pelo QR code.
 *
 * Duas rotas, e a separação é intencional:
 *
 * POST /api/nota-fiscal/ler     — consulta, pode repetir, não grava nada
 * POST /api/nota-fiscal/aplicar — grava no estoque, idempotente por chave
 *
 * Juntar as duas economizaria uma requisição e tiraria do usuário a chance de
 * conferir: a leitura é o momento em que ele vê o que veio e escolhe.
 */
@RestController
@RequestMapping("/api/nota-fiscal")
@Tag(name = "Nota fiscal")
public class NotaFiscalController {

    private final NotaFiscalService service;

    public NotaFiscalController(NotaFiscalService service) {
        this.service = service;
    }

    @PostMapping("/ler")
    @Operation(summary = "Lê o cupom a partir do texto do QR code e devolve os itens para conferência")
    public NotaFiscalService.LeituraNota ler(@AuthenticationPrincipal User user,
            @RequestBody LerNotaRequest request) {

        return service.ler(user, request.texto());
    }

    @PostMapping("/aplicar")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Aplica no estoque os itens escolhidos. A mesma nota não soma duas vezes")
    public NotaAplicada aplicar(@AuthenticationPrincipal User user,
            @RequestBody AplicarNotaRequest request) {

        return service.aplicar(user, request.chave(), request.itens());
    }

    /** {@code texto} é o conteúdo bruto lido do QR code. */
    public record LerNotaRequest(String texto) {
    }

    public record AplicarNotaRequest(String chave, List<NotaFiscalService.ItemConferencia> itens) {
    }
}
