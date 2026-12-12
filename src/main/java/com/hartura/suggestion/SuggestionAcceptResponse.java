package com.hartura.suggestion;

public record SuggestionAcceptResponse(
        String suggestionId,
        String listId,
        String itemName,
        boolean listCreated,
        boolean itemAdded) {
}