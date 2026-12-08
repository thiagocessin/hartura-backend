package com.hartura.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import com.hartura.auth.User;
import com.hartura.list.ShoppingList;
import com.hartura.purchase.Purchase;

class HistoryServiceTest {

    @Test
    void preencheTipoDaListaEmComprasHistoricasSemListType() {
        MongoTemplate mongoTemplate = org.mockito.Mockito.mock(MongoTemplate.class);
        HistoryService service = new HistoryService(mongoTemplate);

        User user = new User();
        user.setId("user-1");
        user.setHouseholdId("household-1");

        Purchase purchase = new Purchase();
        purchase.setId("purchase-1");
        purchase.setListId("list-1");
        purchase.setHouseholdId("household-1");
        purchase.setCompletedAt(Instant.parse("2026-01-01T10:00:00Z"));

        ShoppingList list = new ShoppingList();
        list.setId("list-1");
        list.setHouseholdId("household-1");
        list.setType(ShoppingList.ListType.WEEKLY);

        when(mongoTemplate.find(any(Query.class), eq(Purchase.class)))
                .thenReturn(List.of(purchase));
        when(mongoTemplate.find(any(Query.class), eq(ShoppingList.class)))
                .thenReturn(List.of(list));

        HistoryPage page = service.listar(user, null, 20);

        assertEquals(ShoppingList.ListType.WEEKLY, page.purchases().get(0).getListType());
    }
}
