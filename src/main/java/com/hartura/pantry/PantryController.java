package com.hartura.pantry;

import java.math.BigDecimal;
import java.util.List;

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

    /*
     * ALTERADO: /summary passou a aceitar os mesmos filtros da listagem.
     *
     * Antes ele agregava a residência inteira, sem recorte. O contador ao lado
     * de um filtro mostrava o total global daquela dimensão, enquanto a lista
     * aplicava todos os filtros ativos — então "Geladeira 10" com "Em dia" e
     * "Geladeira" marcados trazia 4 itens. O número não prometia o que entregava.
     *
     * O serviço aplica todos os filtros MENOS o da dimensão que está contando:
     * o chip de local ignora o local e respeita o status, e vice-versa. Assim
     * cada número é exatamente o que aquele clique vai mostrar.
     */
    @GetMapping("/summary")
    public PantrySummary resumo(@AuthenticationPrincipal User user,
            @RequestParam(required = false) PantryStatus status,
            @RequestParam(required = false) PantryLocation location,
            @RequestParam(required = false) String q) {

        return pantryService.resumo(user, status, location, q);
    }

    /*
     * NOVO (Fase 1.5): fila de conferência da home.
     *
     * /review convive com /{id} pelo mesmo motivo que /summary já convive: o
     * Spring prefere o padrão literal ao variável.
     */
    @GetMapping("/review")
    public List<PantryItem> revisao(@AuthenticationPrincipal User user,
            @RequestParam(defaultValue = "3") int limit) {
        return pantryService.revisao(user, limit);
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