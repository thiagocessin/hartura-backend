package com.hartura.list;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import com.hartura.auth.User;
import com.hartura.common.TextNormalizer;

@Service
public class ListService {

    private final ShoppingListRepository repository;

    public ListService(ShoppingListRepository repository) {
        this.repository = repository;
    }

    public ShoppingList criar(User user, CreateListRequest request) {
        exigirNome(request.name());

        ShoppingList lista = new ShoppingList();
        lista.setOwnerId(user.getId());
        lista.setHouseholdId(householdDe(user));
        lista.setName(request.name().trim());
        lista.setType(request.type() != null ? request.type() : ShoppingList.ListType.ONE_OFF);
        lista.setStatus(ShoppingList.ListStatus.ACTIVE);

        if (request.items() != null) {
            request.items().forEach(item -> lista.getItems().add(novoItem(item)));
        }
        return repository.save(lista);
    }

    public Page<ShoppingList> listar(User user,
            ShoppingList.ListStatus status,
            Pageable pageable) {
        String household = householdDe(user);
        return status == null
                ? repository.findByHouseholdId(household, pageable)
                : repository.findByHouseholdIdAndStatus(household, status, pageable);
    }

    public ShoppingList buscar(User user, String id) {
        return repository.findByIdAndHouseholdId(id, householdDe(user))
                .orElseThrow(() -> new ListaNaoEncontradaException(id));
    }

    public ShoppingList atualizar(User user, String id, PatchListRequest request) {
        ShoppingList lista = buscar(user, id);

        if (request.name() != null) {
            exigirNome(request.name());
            lista.setName(request.name().trim());
        }
        if (request.type() != null) {
            lista.setType(request.type());
        }
        if (request.status() != null) {
            lista.setStatus(request.status());
        }
        return repository.save(lista);
    }

    public void remover(User user, String id) {
        repository.delete(buscar(user, id));
    }

    public ShoppingList adicionarItem(User user, String listId, CreateListRequest.ItemRequest request) {
        exigirNome(request.name());

        ShoppingList lista = buscar(user, listId);
        lista.getItems().add(novoItem(request));
        return repository.save(lista);
    }

    public ShoppingList atualizarItem(User user,
            String listId,
            String itemId,
            PatchItemRequest request) {
        ShoppingList lista = buscar(user, listId);
        ListItem item = encontrarItem(lista, itemId);

        if (request.name() != null && !request.name().isBlank()) {
            item.setName(request.name().trim());
            item.setNormalizedName(TextNormalizer.normalize(request.name()));
        }
        if (request.quantity() != null) {
            item.setQuantity(request.quantity());
        }
        if (request.unit() != null) {
            item.setUnit(request.unit());
        }
        if (request.category() != null) {
            item.setCategory(request.category());
        }
        if (request.checked() != null) {
            item.setChecked(request.checked());
        }
        if (request.price() != null) {
            item.setPrice(request.price());
        }
        if (request.notes() != null) {
            item.setNotes(request.notes());
        }

        return repository.save(lista);
    }

    public ShoppingList removerItem(User user, String listId, String itemId) {
        ShoppingList lista = buscar(user, listId);
        lista.getItems().removeIf(item -> item.getId().equals(itemId));
        return repository.save(lista);
    }

    private ListItem novoItem(CreateListRequest.ItemRequest request) {
        ListItem item = new ListItem();
        item.setId(UUID.randomUUID().toString());
        item.setName(request.name().trim());
        item.setNormalizedName(TextNormalizer.normalize(request.name()));
        item.setQuantity(request.quantity() != null ? request.quantity() : BigDecimal.ONE);
        item.setUnit(request.unit());
        item.setCategory(request.category());
        item.setNotes(request.notes());
        return item;
    }

    private ListItem encontrarItem(ShoppingList lista, String itemId) {
        return lista.getItems().stream()
                .filter(item -> item.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ItemNaoEncontradoException(itemId));
    }

    private String householdDe(User user) {
        return user.getHouseholdId() != null ? user.getHouseholdId() : user.getId();
    }

    private void exigirNome(String nome) {
        if (nome == null || nome.isBlank()) {
            throw new IllegalArgumentException("O nome da lista e do item é obrigatório");
        }
    }
}