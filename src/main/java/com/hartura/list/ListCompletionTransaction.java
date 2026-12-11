package com.hartura.list;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hartura.auth.User;
import com.hartura.pantry.PantryService;
import com.hartura.purchase.Purchase;
import com.hartura.purchase.PurchaseService;

@Service
public class ListCompletionTransaction {

    private final MongoTemplate mongo;
    private final ShoppingListRepository repository;
    private final PantryService pantryService;
    private final PurchaseService purchaseService;

    public ListCompletionTransaction(MongoTemplate mongo, ShoppingListRepository repository,
            PantryService pantryService, PurchaseService purchaseService) {
        this.mongo = mongo;
        this.repository = repository;
        this.pantryService = pantryService;
        this.purchaseService = purchaseService;
    }

    @Transactional
    public CompleteListResponse completar(User user, String household, String listId, String recordId) {
        try {
            mongo.insert(new ListCompletionRecord(recordId, user.getId(), household, listId, null,
                    Instant.now().plus(Duration.ofHours(24))));
        } catch (DuplicateKeyException e) {
            throw new OperacaoEmAndamentoException();
        }

        ShoppingList lista = repository.findByIdAndHouseholdId(listId, household)
                .orElseThrow(() -> new ListaNaoEncontradaException(listId));
        if (lista.getStatus() != ShoppingList.ListStatus.ACTIVE) {
            throw new ListaNaoConcluivelException(lista.getStatus().name());
        }

        List<ListItem> comprados = lista.getItems().stream().filter(ListItem::isChecked).toList();
        if (comprados.isEmpty()) {
            throw new NenhumItemCompradoException();
        }
        List<ListItem> restantes = lista.getItems().stream().filter(item -> !item.isChecked()).toList();

        Instant completedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Query claim = Query.query(Criteria.where("_id").is(listId)
                .and("householdId").is(household)
                .and("status").is(ShoppingList.ListStatus.ACTIVE));
        ShoppingList claimed = mongo.findAndModify(claim,
                new Update().set("status", ShoppingList.ListStatus.COMPLETED)
                        .set("completedAt", completedAt).set("updatedAt", completedAt),
                ShoppingList.class);
        if (claimed == null) {
            throw new OperacaoEmAndamentoException();
        }

        Purchase purchase = purchaseService.registrar(lista, user.getId(), household, comprados);
        int naDespensa = pantryService.aplicarCompra(user, household, comprados);

        String proximaListaId = null;
        if (!restantes.isEmpty()) {
            ShoppingList proxima = new ShoppingList();
            proxima.setOwnerId(user.getId());
            proxima.setHouseholdId(household);
            proxima.setName(lista.getName() + " (continuação)");
            proxima.setType(lista.getType());
            proxima.setStatus(ShoppingList.ListStatus.ACTIVE);
            proxima.getItems().addAll(restantes);
            proximaListaId = repository.save(proxima).getId();
        }

        CompleteListResponse response = new CompleteListResponse(lista.getId(), purchase.getId(), naDespensa,
                restantes.size(), proximaListaId, purchase.getTotal(), completedAt);
        var result = mongo.updateFirst(Query.query(Criteria.where("_id").is(recordId)),
                new Update().set("response", response)
                        .set("expiresAt", Instant.now().plus(Duration.ofHours(24))),
                ListCompletionRecord.class);
        if (result.getMatchedCount() != 1) {
            throw new IllegalStateException("Registro de idempotência não encontrado na transação");
        }
        return response;
    }
}
