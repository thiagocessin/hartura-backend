package com.hartura.list;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("list_completion_idempotency")
public record ListCompletionRecord(
        @Id String id,
        String userId,
        String householdId,
        String listId,
        CompleteListResponse response,
        Instant expiresAt) {
}
