package com.hartura.list;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import com.hartura.list.ShoppingList.ListStatus;
import com.hartura.pantry.PantryItem;

public interface ShoppingListRepository extends MongoRepository<ShoppingList, String> {

        Optional<ShoppingList> findByIdAndHouseholdId(String id, String householdId);

        Page<ShoppingList> findByHouseholdId(String householdId, Pageable pageable);

        Page<ShoppingList> findByHouseholdIdAndStatus(String householdId,
                        ShoppingList.ListStatus status,
                        Pageable pageable);

        Optional<ShoppingList> findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                        String householdId, ShoppingList.ListStatus status);

        Page<ShoppingList> findByOwnerIdAndHouseholdIdNot(String ownerId, String householdId, Pageable pageable);
}