package com.hartura.pantry;

public record RepurchaseResponse(String listId,
        String itemName,
        boolean listCreated,
        boolean itemAdded) {
}