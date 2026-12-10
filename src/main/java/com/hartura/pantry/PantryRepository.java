package com.hartura.pantry;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface PantryRepository extends MongoRepository<PantryItem, String> {

    List<PantryItem> findByHouseholdIdAndStatusIn(String householdId, Collection<PantryStatus> statuses);

    Optional<PantryItem> findByIdAndHouseholdId(String id, String householdId);

    Optional<PantryItem> findByHouseholdIdAndNormalizedName(String householdId, String normalizedName);
}