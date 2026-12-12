package com.hartura.suggestion;

import java.math.BigDecimal;
import java.time.Instant;

public record SuggestionResponse(
        String id,
        String itemName,
        String normalizedName,
        SuggestionRule rule,
        SuggestionAction action,
        BigDecimal suggestedQuantity,
        String unit,
        String category,
        String message,
        String reason,
        Instant shownAt) {

    public static SuggestionResponse from(Suggestion suggestion) {
        return new SuggestionResponse(
                suggestion.getId(),
                suggestion.getItemName(),
                suggestion.getNormalizedName(),
                suggestion.getRule(),
                suggestion.getAction(),
                suggestion.getSuggestedQuantity(),
                suggestion.getUnit(),
                suggestion.getCategory(),
                suggestion.getMessage(),
                suggestion.getReason(),
                suggestion.getShownAt());
    }
}