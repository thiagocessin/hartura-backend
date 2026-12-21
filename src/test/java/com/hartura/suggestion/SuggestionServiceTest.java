package com.hartura.suggestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.hartura.auth.User;
import com.hartura.list.CreateListRequest;
import com.hartura.list.ListItem;
import com.hartura.list.ListService;
import com.hartura.list.ShoppingList;
import com.hartura.list.ShoppingListRepository;

@ExtendWith(MockitoExtension.class)
class SuggestionServiceTest {

    @Mock
    private SuggestionRepository suggestionRepository;

    @Mock
    private ShoppingListRepository shoppingListRepository;

    @Mock
    private SuggestionEngine suggestionEngine;

    @Mock
    private ListService listService;

    private SuggestionService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new SuggestionService(
                suggestionRepository,
                shoppingListRepository,
                suggestionEngine,
                listService);

        user = new User();
        user.setId("user-1");
        user.setHouseholdId("household-1");
    }

    @Test
    void listsAndPersistsNewSuggestion() {
        Suggestion candidate = suggestion("coffee-1", "Café", "cafe");
        when(shoppingListRepository
                .findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                        "household-1", ShoppingList.ListStatus.ACTIVE))
                .thenReturn(Optional.empty());
        when(suggestionEngine.calculate(eq(user), any())).thenReturn(List.of(candidate));
        when(suggestionRepository
                .existsByHouseholdIdAndNormalizedNameAndActionAndDismissedUntilAfter(
                        eq("household-1"), eq("cafe"), eq(SuggestionAction.DISMISSED), any()))
                .thenReturn(false);
        when(suggestionRepository
                .findFirstByHouseholdIdAndNormalizedNameAndActionOrderByShownAtDesc(
                        "household-1", "cafe", SuggestionAction.SHOWN))
                .thenReturn(Optional.empty());
        when(suggestionRepository.save(candidate)).thenReturn(candidate);

        List<SuggestionResponse> response = service.list(user);

        assertEquals(1, response.size());
        assertEquals("coffee-1", response.get(0).id());
        verify(suggestionRepository).save(candidate);
    }

    @Test
    void ignoresDismissedItemDuringSilenceWindow() {
        when(shoppingListRepository
                .findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                        "household-1", ShoppingList.ListStatus.ACTIVE))
                .thenReturn(Optional.empty());
        when(suggestionEngine.calculate(eq(user), any()))
                .thenReturn(List.of(suggestion("coffee-1", "Café", "cafe")));
        when(suggestionRepository
                .existsByHouseholdIdAndNormalizedNameAndActionAndDismissedUntilAfter(
                        eq("household-1"), eq("cafe"), eq(SuggestionAction.DISMISSED), any()))
                .thenReturn(true);

        assertTrue(service.list(user).isEmpty());
        verify(suggestionRepository, never()).save(any());
    }

    @Test
    void ignoresItemAlreadyOnActiveList() {
        ShoppingList list = list("list-1", "cafe");
        when(shoppingListRepository
                .findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                        "household-1", ShoppingList.ListStatus.ACTIVE))
                .thenReturn(Optional.of(list));
        when(suggestionEngine.calculate(eq(user), any()))
                .thenReturn(List.of(suggestion("coffee-1", "Café", "cafe")));

        assertTrue(service.list(user).isEmpty());
        verify(suggestionRepository, never()).save(any());
    }

    @Test
    void acceptsSuggestionCreatingActiveList() {
        Suggestion suggestion = suggestion("coffee-1", "Café", "cafe");
        ShoppingList created = list("list-1");

        when(suggestionRepository.findByIdAndHouseholdId("coffee-1", "household-1"))
                .thenReturn(Optional.of(suggestion));
        when(shoppingListRepository
                .findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                        "household-1", ShoppingList.ListStatus.ACTIVE))
                .thenReturn(Optional.empty());
        when(listService.criar(eq(user), any(CreateListRequest.class))).thenReturn(created);
        when(suggestionRepository.save(suggestion)).thenReturn(suggestion);

        SuggestionAcceptResponse response = service.accept(user, "coffee-1");

        assertTrue(response.listCreated());
        assertTrue(response.itemAdded());
        assertEquals(SuggestionAction.ACCEPTED, suggestion.getAction());
        verify(listService).adicionarItem(
                eq(user), eq("list-1"), isNull(), any(CreateListRequest.ItemRequest.class));
    }

    @Test
    void acceptsSuggestionWithoutDuplicatingItem() {
        Suggestion suggestion = suggestion("coffee-1", "Café", "cafe");
        ShoppingList active = list("list-1", "cafe");

        when(suggestionRepository.findByIdAndHouseholdId("coffee-1", "household-1"))
                .thenReturn(Optional.of(suggestion));
        when(shoppingListRepository
                .findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                        "household-1", ShoppingList.ListStatus.ACTIVE))
                .thenReturn(Optional.of(active));
        when(suggestionRepository.save(suggestion)).thenReturn(suggestion);

        SuggestionAcceptResponse response = service.accept(user, "coffee-1");

        assertFalse(response.listCreated());
        assertFalse(response.itemAdded());
        verify(listService, never()).adicionarItem(any(), anyString(), nullable(Long.class), any());
    }

    @Test
    void dismissesSuggestionForSevenDays() {
        Suggestion suggestion = suggestion("coffee-1", "Café", "cafe");
        Instant before = Instant.now().plus(6, ChronoUnit.DAYS);

        when(suggestionRepository.findByIdAndHouseholdId("coffee-1", "household-1"))
                .thenReturn(Optional.of(suggestion));
        when(suggestionRepository.save(suggestion)).thenReturn(suggestion);

        SuggestionResponse response = service.dismiss(user, "coffee-1");

        assertEquals(SuggestionAction.DISMISSED, response.action());
        assertEquals(SuggestionAction.DISMISSED, suggestion.getAction());
        assertTrue(suggestion.getDismissedUntil().isAfter(before));
        assertTrue(suggestion.getDismissedUntil()
                .isBefore(Instant.now().plus(8, ChronoUnit.DAYS)));
    }

    @Test
    void rejectsAlreadyAnsweredSuggestion() {
        Suggestion suggestion = suggestion("coffee-1", "Café", "cafe");
        suggestion.setAction(SuggestionAction.DISMISSED);

        when(suggestionRepository.findByIdAndHouseholdId("coffee-1", "household-1"))
                .thenReturn(Optional.of(suggestion));

        assertThrows(IllegalStateException.class,
                () -> service.accept(user, "coffee-1"));
        verify(shoppingListRepository, never())
                .findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(anyString(), any());
    }

    @Test
    void doesNotFindSuggestionFromAnotherHousehold() {
        when(suggestionRepository.findByIdAndHouseholdId("other", "household-1"))
                .thenReturn(Optional.empty());

        assertThrows(SuggestionNaoEncontradaException.class,
                () -> service.accept(user, "other"));
    }

    private Suggestion suggestion(String id, String name, String normalizedName) {
        Suggestion suggestion = new Suggestion();
        suggestion.setId(id);
        suggestion.setOwnerId("user-1");
        suggestion.setHouseholdId("household-1");
        suggestion.setItemName(name);
        suggestion.setNormalizedName(normalizedName);
        suggestion.setRule(SuggestionRule.LOW_STOCK);
        suggestion.setAction(SuggestionAction.SHOWN);
        suggestion.setSuggestedQuantity(BigDecimal.ONE);
        suggestion.setUnit("un");
        suggestion.setCategory("Mercearia");
        suggestion.setMessage(name + " está acabando.");
        suggestion.setReason("Estoque baixo.");
        suggestion.setShownAt(Instant.now());
        return suggestion;
    }

    private ShoppingList list(String id, String... normalizedNames) {
        ShoppingList list = new ShoppingList();
        list.setId(id);
        list.setHouseholdId("household-1");
        list.setStatus(ShoppingList.ListStatus.ACTIVE);
        list.setItems(new ArrayList<>());

        for (String normalizedName : normalizedNames) {
            ListItem item = new ListItem();
            item.setId("item-" + normalizedName);
            item.setName(normalizedName);
            item.setNormalizedName(normalizedName);
            list.getItems().add(item);
        }
        return list;
    }
}
