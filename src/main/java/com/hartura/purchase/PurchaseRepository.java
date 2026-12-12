package com.hartura.purchase;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PurchaseRepository extends MongoRepository<Purchase, String> {

    Page<Purchase> findByHouseholdId(
            String householdId,
            Pageable pageable);

    List<Purchase> findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(
            String householdId,
            Instant completedAt);
}