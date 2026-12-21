package com.hartura.list;

public record PatchListRequest(String name,
                ShoppingList.ListType type,
                ShoppingList.ListStatus status,
                Long version) // NOVO: versão da lista que o cliente leu. Opcional.
{
}