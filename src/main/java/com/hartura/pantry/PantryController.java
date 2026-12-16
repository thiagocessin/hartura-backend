package com.hartura.pantry;

import java.math.BigDecimal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hartura.auth.User;

@RestController
@RequestMapping("/api/pantry")
public class PantryController {

    private final PantryService pantryService;
    private final RepurchaseService repurchaseService;

    public PantryController(PantryService pantryService, RepurchaseService repurchaseService) {
        this.pantryService = pantryService;
        this.repurchaseService = repurchaseService;
    }

    @GetMapping
    public Page<PantryItem> listar(@AuthenticationPrincipal User user,
            @RequestParam(required = false) PantryStatus status,
            @RequestParam(required = false) PantryLocation location,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 50) Pageable pageable) {

        return pantryService.listar(user, status, location, q, pageable);

    }

    @GetMapping("/summary")
    public PantrySummary resumo(@AuthenticationPrincipal User user) {
        return pantryService.resumo(user);
    }

    @GetMapping("/{id}")
    public PantryItem buscar(@AuthenticationPrincipal User user, @PathVariable String id) {
        return pantryService.buscar(user, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PantryItem criar(@AuthenticationPrincipal User user,
            @RequestBody CreatePantryRequest request) {
        return pantryService.criar(user, request);
    }

    @PatchMapping("/{id}")
    public PantryItem atualizar(@AuthenticationPrincipal User user,
            @PathVariable String id,
            @RequestBody PatchPantryRequest request) {
        return pantryService.atualizar(user, id, request);
    }

    @PatchMapping("/{id}/quantity")
    public PantryItem ajustarQuantidade(@AuthenticationPrincipal User user,
            @PathVariable String id,
            @RequestBody QuantityRequest request) {
        return pantryService.ajustarQuantidade(user, id, request.quantity());
    }

    /*
     * NOVO (Fase 1): resposta à pergunta de consumo.
     *
     * POST e não PATCH de propósito: confirmar registra um FATO que aconteceu
     * ("ainda tem", "acabou"), não edita campo do item. O dado que ele produz é
     * observação sobre o consumo, e é isso que a Fase 2 vai calibrar.
     *
     * Devolve 200 com o PantryItem e não 204: o front precisa do consumo e da
     * quantidade atualizados para recalcular a previsão sem uma segunda chamada.
     *
     * Caminho seguinte ao padrão já existente (/{id}/repurchase, /{id}/quantity),
     * para o recurso ficar óbvio na URL.
     */
    @PostMapping("/{id}/confirm")
    public PantryItem confirmar(@AuthenticationPrincipal User user,
            @PathVariable String id,
            @RequestBody ConfirmRequest request) {
        return pantryService.confirmar(user, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remover(@AuthenticationPrincipal User user, @PathVariable String id) {
        pantryService.remover(user, id);
    }

    @PostMapping("/{id}/repurchase")
    public RepurchaseResponse repor(@AuthenticationPrincipal User user, @PathVariable String id) {
        return repurchaseService.repor(user, id);
    }
}