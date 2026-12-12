package com.hartura.suggestion;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface SuggestionRepository extends MongoRepository<Suggestion, String> {

    List<Suggestion> findByHouseholdIdAndAction(
            String householdId,
            SuggestionAction action);

    Optional<Suggestion> findByIdAndHouseholdId(
            String id,
            String householdId);

    Optional<Suggestion> findFirstByHouseholdIdAndNormalizedNameAndActionOrderByShownAtDesc(
            String householdId,
            String normalizedName,
            SuggestionAction action);

    boolean existsByHouseholdIdAndNormalizedNameAndActionAndDismissedUntilAfter(
            String householdId,
            String normalizedName,
            SuggestionAction action,
            Instant instant);
}