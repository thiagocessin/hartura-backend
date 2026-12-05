package com.hartura.list;

import java.math.BigDecimal;
import java.util.List;

public record CreateListRequest(String name,
        ShoppingList.ListType type,
        List<ItemRequest> items) {

    public record ItemRequest(String name,
            BigDecimal quantity,
            String unit,
            String category,
            String notes) {
    }
}