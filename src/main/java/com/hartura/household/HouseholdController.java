package com.hartura.household;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;

import com.hartura.auth.User;

/**
 * NOVO ARQUIVO: rotas da casa (família).
 *
 * POST /api/household/invites -> gera o convite (201, devolve token e validade)
 * POST /api/household/join -> entra na casa usando o token (204)
 * GET /api/household/members -> lista os membros da casa
 *
 * O token vai no corpo do POST, e não na URL, para não aparecer em logs de
 * acesso.
 */
@RestController
@RequestMapping("/api/household")
public class HouseholdController {

    private final HouseholdService householdService;

    public HouseholdController(HouseholdService householdService) {
        this.householdService = householdService;
    }

    @PostMapping("/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public HouseholdService.ConviteResponse criarConvite(@AuthenticationPrincipal User user) {
        return householdService.criarConvite(user);
    }

    @PostMapping("/join")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void entrar(@AuthenticationPrincipal User user,
            @RequestBody EntrarRequest request) {
        householdService.entrar(user, request.token());
    }

    @GetMapping("/members")
    public List<HouseholdService.MembroResponse> membros(@AuthenticationPrincipal User user) {
        return householdService.membros(user);
    }

    @DeleteMapping("/members/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removerMembro(@AuthenticationPrincipal User user, @PathVariable String id) {
        householdService.removerMembro(user, id);
    }

    @PostMapping("/invites/email")
    @ResponseStatus(HttpStatus.CREATED)
    public HouseholdService.ConviteEmailResponse convidarPorEmail(
            @AuthenticationPrincipal User user,
            @RequestBody ConvidarEmailRequest request) {
        return householdService.convidarPorEmail(user, request.email());
    }

    @GetMapping("/invites/pendentes")
    public List<HouseholdService.ConvitePendenteResponse> pendentes(
            @AuthenticationPrincipal User user) {
        return householdService.pendentes(user);
    }

    @PostMapping("/invites/{id}/aceitar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void aceitar(@AuthenticationPrincipal User user, @PathVariable String id) {
        householdService.aceitarConvite(user, id);
    }

    @PostMapping("/invites/{id}/recusar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void recusar(@AuthenticationPrincipal User user, @PathVariable String id) {
        householdService.recusarConvite(user, id);
    }

    /** Corpo do POST /members/remove: {"membroId": "..."} */
    public record RemoverMembroRequest(String membroId) {
    }

    /** Corpo do POST /join: {"token": "..."}. */
    public record EntrarRequest(String token) {
    }

    public record ConvidarEmailRequest(String email) {
    }

}