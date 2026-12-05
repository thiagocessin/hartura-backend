package com.hartura.list;

public record PatchListRequest(String name,
        ShoppingList.ListType type,
        ShoppingList.ListStatus status) {
}