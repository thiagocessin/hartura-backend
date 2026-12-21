package com.hartura.list;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import com.hartura.auth.User;
import com.hartura.pantry.PantryService;
import com.hartura.purchase.Purchase;
import com.hartura.purchase.PurchaseService;
import com.mongodb.client.result.UpdateResult;

class ListCompletionTransactionTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final ShoppingListRepository repository = mock(ShoppingListRepository.class);
    private final PantryService pantry = mock(PantryService.class);
    private final PurchaseService purchases = mock(PurchaseService.class);
    private final ListCompletionTransaction transaction = new ListCompletionTransaction(mongo, repository, pantry,
            purchases);
    private final User user = new User();
    private final ShoppingList list = new ShoppingList();

    @BeforeEach
    void setUp() {
        user.setId("user-1");
        list.setId("list-1");
        list.setStatus(ShoppingList.ListStatus.ACTIVE);
        ListItem item = new ListItem();
        item.setChecked(true);
        list.getItems().add(item);
    }

    @Test
    void gravaRespostaDepoisDaCompraEDaDespensa() {
        Purchase purchase = new Purchase();
        purchase.setId("purchase-1");
        purchase.setTotal(BigDecimal.TEN);
        when(repository.findByIdAndHouseholdId("list-1", "household-1")).thenReturn(java.util.Optional.of(list));
        when(mongo.findAndModify(any(Query.class), any(Update.class), eq(ShoppingList.class))).thenReturn(list);
        when(purchases.registrar(eq(list), eq("user-1"), eq("household-1"), any())).thenReturn(purchase);
        when(pantry.aplicarCompra(eq(user), eq("household-1"), any())).thenReturn(1);
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(ListCompletionRecord.class)))
                .thenReturn(UpdateResult.acknowledged(1, 1L, null));

        CompleteListResponse response = transaction.completar(
                user, "household-1", "list-1", "record-1", true);

        assertEquals("purchase-1", response.purchaseId());
        InOrder order = inOrder(mongo, purchases, pantry);
        order.verify(mongo).insert(any(ListCompletionRecord.class));
        order.verify(mongo).findAndModify(any(Query.class), any(Update.class), eq(ShoppingList.class));
        order.verify(purchases).registrar(eq(list), eq("user-1"), eq("household-1"), any());
        order.verify(pantry).aplicarCompra(eq(user), eq("household-1"), any());
        order.verify(mongo).updateFirst(any(Query.class), any(Update.class), eq(ListCompletionRecord.class));
    }

    @Test
    void falhaNaDespensaNaoGravaRespostaDeSucesso() {
        Purchase purchase = new Purchase();
        when(repository.findByIdAndHouseholdId("list-1", "household-1")).thenReturn(java.util.Optional.of(list));
        when(mongo.findAndModify(any(Query.class), any(Update.class), eq(ShoppingList.class))).thenReturn(list);
        when(purchases.registrar(eq(list), eq("user-1"), eq("household-1"), any())).thenReturn(purchase);
        when(pantry.aplicarCompra(eq(user), eq("household-1"), any())).thenThrow(new IllegalStateException("erro"));

        assertThrows(IllegalStateException.class,
                () -> transaction.completar(user, "household-1", "list-1", "record-1", true));
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(ListCompletionRecord.class));
    }

    @Test
    void chaveEmDisputaNaoExecutaCompra() {
        when(mongo.insert(any(ListCompletionRecord.class))).thenThrow(new DuplicateKeyException("duplicate"));

        assertThrows(OperacaoEmAndamentoException.class,
                () -> transaction.completar(user, "household-1", "list-1", "record-1", true));
        verify(purchases, never()).registrar(any(), any(), any(), any());
    }
}
