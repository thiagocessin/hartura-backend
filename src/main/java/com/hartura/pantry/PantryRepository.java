package com.hartura.pantry;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PantryRepository extends MongoRepository<PantryItem, String> {

    Page<PantryItem> findByHouseholdId(String householdId, Pageable pageable);

    Page<PantryItem> findByHouseholdIdAndStatus(String householdId, PantryStatus status, Pageable pageable);

    Page<PantryItem> findByHouseholdIdAndLocation(String householdId, PantryLocation location, Pageable pageable);

    Page<PantryItem> findByHouseholdIdAndStatusAndLocation(String householdId,
            PantryStatus status,
            PantryLocation location,
            Pageable pageable);

    List<PantryItem> findByHouseholdIdAndStatusIn(String householdId, Collection<PantryStatus> statuses);

    Optional<PantryItem> findByIdAndHouseholdId(String id, String householdId);

    Optional<PantryItem> findByHouseholdIdAndNormalizedName(String householdId, String normalizedName);
}