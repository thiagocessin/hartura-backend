package com.hartura.suggestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.hartura.auth.User;
import com.hartura.pantry.PantryItem;
import com.hartura.pantry.PantryRepository;
import com.hartura.pantry.PantryStatus;
import com.hartura.purchase.Purchase;
import com.hartura.purchase.Purchase.PurchasedItem;
import com.hartura.purchase.PurchaseRepository;

@ExtendWith(MockitoExtension.class)
class SuggestionEngineTest {

    @Mock
    private PantryRepository pantryRepository;

    @Mock
    private PurchaseRepository purchaseRepository;

    private SuggestionEngine engine;
    private User user;

    @BeforeEach
    void setUp() {
        engine = new SuggestionEngine(pantryRepository, purchaseRepository);
        user = new User();
        user.setId("user-1");
        user.setHouseholdId("household-1");
    }

    @Test
    void suggestsItemWithLowStock() {
        when(pantryRepository.findByHouseholdId(anyString()))
                .thenReturn(List.of(pantryItem("Café", "cafe", "1", "2")));
        when(purchaseRepository
                .findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(anyString(), any()))
                .thenReturn(List.of());

        List<Suggestion> suggestions = engine.calculate(
                user, Instant.parse("2026-12-11T12:00:00Z"));

        assertEquals(1, suggestions.size());
        assertEquals(SuggestionRule.LOW_STOCK, suggestions.get(0).getRule());
        assertEquals(0, new BigDecimal("2.0").compareTo(
                suggestions.get(0).getSuggestedQuantity()));
    }

    @Test
    void suggestsRepurchaseNearAverageInterval() {
        Instant now = Instant.parse("2026-03-02T10:00:00Z");

        when(pantryRepository.findByHouseholdId(anyString()))
                .thenReturn(List.of());
        when(purchaseRepository
                .findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(anyString(), any()))
                .thenReturn(List.of(
                        purchase(Instant.parse("2026-01-01T10:00:00Z"), "Café", "cafe", "1"),
                        purchase(Instant.parse("2026-01-22T10:00:00Z"), "Café", "cafe", "1"),
                        purchase(Instant.parse("2026-02-12T10:00:00Z"), "Café", "cafe", "1")));

        List<Suggestion> suggestions = engine.calculate(user, now);

        assertEquals(1, suggestions.size());
        assertEquals(SuggestionRule.REPURCHASE_INTERVAL, suggestions.get(0).getRule());
        assertTrue(suggestions.get(0).getReason().contains("21 dias"));
    }

    @Test
    void requiresThreePurchasesForInterval() {
        Instant now = Instant.parse("2026-12-11T12:00:00Z");

        when(pantryRepository.findByHouseholdId(anyString()))
                .thenReturn(List.of());
        when(purchaseRepository
                .findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(anyString(), any()))
                .thenReturn(List.of(
                        purchase(now.minus(45, ChronoUnit.DAYS), "Café", "cafe", "1"),
                        purchase(now.minus(21, ChronoUnit.DAYS), "Café", "cafe", "1")));

        assertTrue(engine.calculate(user, now).isEmpty());
    }

    @Test
    void suggestsIncreasingConsumptionAboveThreshold() {
        Instant now = Instant.parse("2026-12-11T12:00:00Z");

        when(pantryRepository.findByHouseholdId(anyString()))
                .thenReturn(List.of());
        when(purchaseRepository
                .findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(anyString(), any()))
                .thenReturn(List.of(
                        purchase(now.minus(140, ChronoUnit.DAYS), "Arroz", "arroz", "10"),
                        purchase(now.minus(30, ChronoUnit.DAYS), "Arroz", "arroz", "12")));

        List<Suggestion> suggestions = engine.calculate(user, now);

        assertEquals(1, suggestions.size());
        assertEquals(SuggestionRule.INCREASING_CONSUMPTION, suggestions.get(0).getRule());
        assertTrue(suggestions.get(0).getReason().contains("20%"));
    }

    @Test
    void doesNotSuggestIncreaseAtExactThreshold() {
        Instant now = Instant.parse("2026-12-11T12:00:00Z");

        when(pantryRepository.findByHouseholdId(anyString()))
                .thenReturn(List.of());
        when(purchaseRepository
                .findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(anyString(), any()))
                .thenReturn(List.of(
                        purchase(now.minus(140, ChronoUnit.DAYS), "Arroz", "arroz", "100"),
                        purchase(now.minus(30, ChronoUnit.DAYS), "Arroz", "arroz", "115")));

        assertTrue(engine.calculate(user, now).isEmpty());
    }

    @Test
    void lowStockHasPriorityOverHistoricalRules() {
        Instant now = Instant.parse("2026-12-11T12:00:00Z");

        when(pantryRepository.findByHouseholdId(anyString()))
                .thenReturn(List.of(pantryItem("Café", "cafe", "0", "1")));
        when(purchaseRepository
                .findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(anyString(), any()))
                .thenReturn(List.of(
                        purchase(now.minus(60, ChronoUnit.DAYS), "Café", "cafe", "1"),
                        purchase(now.minus(40, ChronoUnit.DAYS), "Café", "cafe", "1"),
                        purchase(now.minus(20, ChronoUnit.DAYS), "Café", "cafe", "1")));

        List<Suggestion> suggestions = engine.calculate(user, now);

        assertEquals(1, suggestions.size());
        assertEquals(SuggestionRule.LOW_STOCK, suggestions.get(0).getRule());
    }

    /*
     * REGRESSÃO: a consulta pedia status LOW ou CRITICAL no campo gravado, mas
     * LOW deixou de ser produzido quando SUFFICIENT entrou na régua. O item
     * exatamente no mínimo — o gatilho de compra — nunca era sugerido.
     */
    @Test
    void suggestsItemExactlyAtMinimum() {
        Instant now = Instant.parse("2026-12-11T12:00:00Z");

        when(pantryRepository.findByHouseholdId(anyString()))
                .thenReturn(List.of(pantryItem("Café", "cafe", "2", "2")));
        when(purchaseRepository
                .findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(anyString(), any()))
                .thenReturn(List.of());

        List<Suggestion> suggestions = engine.calculate(user, now);

        assertEquals(1, suggestions.size());
        assertEquals(SuggestionRule.LOW_STOCK, suggestions.get(0).getRule());
        assertTrue(suggestions.get(0).getReason().contains("exatamente o mínimo"));
    }

    /*
     * REGRESSÃO: o status gravado pode estar velho (última escrita) enquanto a
     * estimativa na leitura diz CRITICAL. Quem decide é a estimativa, a mesma
     * que a tela mostra.
     */
    @Test
    void ignoresStoredStatusAndUsesEstimate() {
        Instant now = Instant.parse("2026-12-11T12:00:00Z");

        when(pantryRepository.findByHouseholdId(anyString()))
                .thenReturn(List.of(
                        pantryItem("Café", "cafe", "0", "2", PantryStatus.OK)));
        when(purchaseRepository
                .findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(anyString(), any()))
                .thenReturn(List.of());

        List<Suggestion> suggestions = engine.calculate(user, now);

        assertEquals(1, suggestions.size());
        assertEquals(SuggestionRule.LOW_STOCK, suggestions.get(0).getRule());
    }

    /** Item em dia continua fora da regra de estoque baixo. */
    @Test
    void doesNotSuggestItemWithComfortableStock() {
        Instant now = Instant.parse("2026-12-11T12:00:00Z");

        when(pantryRepository.findByHouseholdId(anyString()))
                .thenReturn(List.of(
                        pantryItem("Café", "cafe", "10", "2", PantryStatus.CRITICAL)));
        when(purchaseRepository
                .findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(anyString(), any()))
                .thenReturn(List.of());

        assertTrue(engine.calculate(user, now).isEmpty());
    }

    private PantryItem pantryItem(
            String name, String normalizedName, String quantity, String minimum) {
        return pantryItem(name, normalizedName, quantity, minimum, PantryStatus.LOW);
    }

    /**
     * Status gravado é passado de propósito: o motor não pode confiar nele.
     */
    private PantryItem pantryItem(
            String name, String normalizedName, String quantity, String minimum,
            PantryStatus storedStatus) {
        PantryItem item = new PantryItem();
        item.setId("pantry-" + normalizedName);
        item.setHouseholdId("household-1");
        item.setName(name);
        item.setNormalizedName(normalizedName);
        item.setQuantity(new BigDecimal(quantity));
        item.setMinQuantity(new BigDecimal(minimum));
        item.setUnit("un");
        item.setCategory("Mercearia");
        item.setStatus(storedStatus);
        return item;
    }

    private Purchase purchase(
            Instant completedAt, String name, String normalizedName, String quantity) {
        PurchasedItem item = new PurchasedItem();
        item.setName(name);
        item.setNormalizedName(normalizedName);
        item.setQuantity(new BigDecimal(quantity));
        item.setUnit("un");
        item.setCategory("Mercearia");

        Purchase purchase = new Purchase();
        purchase.setHouseholdId("household-1");
        purchase.setCompletedAt(completedAt);
        purchase.setItems(List.of(item));
        return purchase;
    }
}
