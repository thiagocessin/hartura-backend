package com.hartura.list;

import java.math.BigDecimal;
import java.time.Instant;

public record CompleteListResponse(String listId,
        String purchaseId,
        int itemsToPantry,
        int itemsRemaining,
        String nextListId,
        BigDecimal totalSpent,
        Instant completedAt) {
}