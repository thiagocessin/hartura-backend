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

    // ALTERADO: novo parâmetro enviarParaEstoque, repassado pelo
    // ListCompletionService.
    @Transactional
    public CompleteListResponse completar(User user, String household, String listId, String recordId,
            boolean enviarParaEstoque) {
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
        // ALTERADO: "restantes" continua calculado, mas agora só serve para contar
        // itemsRemaining na resposta. Não vira mais uma lista automaticamente.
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

        // Mantido: a compra é registrada no histórico, com os itens comprados,
        // independentemente da escolha de estoque.
        Purchase purchase = purchaseService.registrar(lista, user.getId(), household, comprados);

        // ALTERADO: a despensa só recebe os itens quando o usuário escolheu enviar.
        // Quando não envia, naDespensa fica em 0.
        int naDespensa = enviarParaEstoque
                ? pantryService.aplicarCompra(user, household, comprados)
                : 0;

        // ALTERADO: removido o bloco que criava automaticamente a lista "(continuação)"
        // com os itens não marcados. A criação agora é feita pelo usuário, no frontend,
        // com POST /api/lists. O campo nextListId fica null, mas continua na resposta
        // para não quebrar o contrato atual do frontend.
        String proximaListaId = null;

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