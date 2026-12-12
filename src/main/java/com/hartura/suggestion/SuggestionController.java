package com.hartura.suggestion;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hartura.auth.User;

/**
 * Expõe as sugestões e as ações possíveis para cada uma.
 *
 * Todas as rotas exigem autenticação porque começam com /api.
 */
@RestController
@RequestMapping("/api/suggestions")
public class SuggestionController {

    private final SuggestionService suggestionService;

    public SuggestionController(SuggestionService suggestionService) {
        this.suggestionService = suggestionService;
    }

    /**
     * Calcula e devolve as sugestões atualmente disponíveis.
     */
    @GetMapping
    public List<SuggestionResponse> list(
            @AuthenticationPrincipal User user) {

        return suggestionService.list(user);
    }

    /**
     * Aceita a sugestão e adiciona o item à lista ativa.
     */
    @PostMapping("/{id}/accept")
    public SuggestionAcceptResponse accept(
            @AuthenticationPrincipal User user,
            @PathVariable String id) {

        return suggestionService.accept(user, id);
    }

    /**
     * Recusa a sugestão e a silencia por sete dias.
     */
    @PostMapping("/{id}/dismiss")
    public SuggestionResponse dismiss(
            @AuthenticationPrincipal User user,
            @PathVariable String id) {

        return suggestionService.dismiss(user, id);
    }
}