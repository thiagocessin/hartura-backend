package com.hartura.purchase;

import java.math.BigDecimal;
import java.time.Instant;

import com.hartura.list.ShoppingList;

public record PurchaseResponse(
        String id,
        String listName,
        ShoppingList.ListType listType,
        int itemCount,
        BigDecimal total,
        Instant completedAt) {

    public static PurchaseResponse from(Purchase p) {
        return new PurchaseResponse(
                p.getId(), p.getListName(), p.getListType(),
                p.getItemCount(), p.getTotal(), p.getCompletedAt());
    }
}