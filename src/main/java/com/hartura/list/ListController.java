package com.hartura.list;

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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hartura.auth.User;

@RestController
@RequestMapping("/api/lists")
public class ListController {

    private final ListService listService;

    public ListController(ListService listService) {
        this.listService = listService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ShoppingList criar(@AuthenticationPrincipal User user,
            @RequestBody CreateListRequest request) {
        return listService.criar(user, request);
    }

    @GetMapping
    public Page<ShoppingList> listar(@AuthenticationPrincipal User user,
            @RequestParam(required = false) ShoppingList.ListStatus status,
            @PageableDefault(size = 20) Pageable pageable) {
        return listService.listar(user, status, pageable);
    }

    @GetMapping("/{id}")
    public ShoppingList buscar(@AuthenticationPrincipal User user, @PathVariable String id) {
        return listService.buscar(user, id);
    }

    @PatchMapping("/{id}")
    public ShoppingList atualizar(@AuthenticationPrincipal User user,
            @PathVariable String id,
            @RequestBody PatchListRequest request) {
        return listService.atualizar(user, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remover(@AuthenticationPrincipal User user, @PathVariable String id) {
        listService.remover(user, id);
    }

    @PostMapping("/{id}/items")
    public ShoppingList adicionarItem(@AuthenticationPrincipal User user,
            @PathVariable String id,
            @RequestBody CreateListRequest.ItemRequest request) {
        return listService.adicionarItem(user, id, request);
    }

    @PatchMapping("/{id}/items/{itemId}")
    public ShoppingList atualizarItem(@AuthenticationPrincipal User user,
            @PathVariable String id,
            @PathVariable String itemId,
            @RequestBody PatchItemRequest request) {
        return listService.atualizarItem(user, id, itemId, request);
    }

    @DeleteMapping("/{id}/items/{itemId}")
    public ShoppingList removerItem(@AuthenticationPrincipal User user,
            @PathVariable String id,
            @PathVariable String itemId) {
        return listService.removerItem(user, id, itemId);
    }

    // ALTERADO: o corpo agora é opcional (required = false).
    // Sem corpo, request chega como null e o serviço trata como "enviar ao
    // estoque".
    // Assim o frontend atual, que envia {}, continua funcionando.
    @PostMapping("/{id}/complete")
    public CompleteListResponse completar(@AuthenticationPrincipal User user,
            @PathVariable String id,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody(required = false) CompleteListRequest request) {
        // ALTERADO: passa o request para o serviço.
        // O método ListService.completar com 4 parâmetros é criado no passo 3/12.
        return listService.completar(user, id, idempotencyKey, request);
    }
}