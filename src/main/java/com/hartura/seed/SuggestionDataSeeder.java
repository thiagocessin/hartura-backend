package com.hartura.seed;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import com.hartura.auth.User;
import com.hartura.auth.UserRepository;
import com.hartura.list.ListItem;
import com.hartura.list.ShoppingList;
import com.hartura.pantry.PantryItem;
import com.hartura.pantry.PantryLocation;
import com.hartura.pantry.PantryStatus;
import com.hartura.pantry.PantryStatusCalculator;
import com.hartura.purchase.Purchase;
import com.hartura.suggestion.Suggestion;
import com.hartura.suggestion.SuggestionAction;
import com.hartura.suggestion.SuggestionRule;

@Component
@Profile("seed")
public class SuggestionDataSeeder implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(SuggestionDataSeeder.class);

    private final MongoTemplate mongoTemplate;
    private final UserRepository userRepository;
    private final String seedEmail;

    public SuggestionDataSeeder(
            MongoTemplate mongoTemplate,
            UserRepository userRepository,
            @Value("${hartura.seed.email:demo@hartura.local}") String seedEmail) {
        this.mongoTemplate = mongoTemplate;
        this.userRepository = userRepository;
        this.seedEmail = seedEmail.trim().toLowerCase();
    }

    @Override
    public void run(ApplicationArguments args) {
        User user = userRepository.findByEmail(seedEmail)
                .orElseGet(this::createUser);

        if (user.getHouseholdId() == null || user.getHouseholdId().isBlank()) {
            user.setHouseholdId("seed-household-" + user.getId());
            user = userRepository.save(user);
        }

        String householdId = user.getHouseholdId();
        Instant now = Instant.now();

        removeHouseholdData(householdId);
        insertPantry(user, householdId, now);
        insertPurchases(user, householdId, now);
        insertLists(user, householdId, now);
        insertSuggestionEvent(user, householdId, now);

        LOGGER.warn(
                "Dados de sugestões carregados para email={} householdId={}",
                seedEmail,
                householdId);
    }

    private User createUser() {
        User user = new User();
        user.setEmail(seedEmail);
        user.setName("Usuário de Demonstração");
        user.setGoogleId("seed-google-" + seedEmail);
        return userRepository.save(user);
    }

    private void removeHouseholdData(String householdId) {
        Query query = Query.query(Criteria.where("householdId").is(householdId));
        mongoTemplate.remove(query, Suggestion.class);
        mongoTemplate.remove(query, ShoppingList.class);
        mongoTemplate.remove(query, Purchase.class);
        mongoTemplate.remove(query, PantryItem.class);
    }

    private void insertPantry(User user, String householdId, Instant now) {
        List<PantryItem> items = List.of(
                pantry(user, householdId, "Café", "cafe", "1", "2", "pacote",
                        "Mercearia", PantryLocation.PANTRY, 4, now.minus(22, ChronoUnit.DAYS)),
                pantry(user, householdId, "Arroz", "arroz", "2", "2", "kg",
                        "Mercearia", PantryLocation.PANTRY, 5, now.minus(5, ChronoUnit.DAYS)),
                pantry(user, householdId, "Feijão", "feijao", "3", "2", "kg",
                        "Mercearia", PantryLocation.PANTRY, 5, now.minus(18, ChronoUnit.DAYS)),
                pantry(user, householdId, "Leite", "leite", "1", "2", "l",
                        "Laticínios", PantryLocation.FRIDGE, 6, now.minus(9, ChronoUnit.DAYS)),
                pantry(user, householdId, "Óleo de soja", "oleo de soja", "0", "1", "un",
                        "Mercearia", PantryLocation.PANTRY, 3, now.minus(45, ChronoUnit.DAYS)),
                pantry(user, householdId, "Banana", "banana", "4", "3", "kg",
                        "Hortifruti", PantryLocation.FRIDGE, 2, now.minus(4, ChronoUnit.DAYS)),
                pantry(user, householdId, "Detergente", "detergente", "1", "1", "un",
                        "Limpeza", PantryLocation.CLEANING, 3, now.minus(60, ChronoUnit.DAYS)),
                pantry(user, householdId, "Macarrão", "macarrao", "6", "2", "pacote",
                        "Mercearia", PantryLocation.PANTRY, 4, now.minus(25, ChronoUnit.DAYS)),
                pantry(user, householdId, "Queijo", "queijo", "2", "1", "un",
                        "Laticínios", PantryLocation.FRIDGE, 4, now.minus(8, ChronoUnit.DAYS)),
                pantry(user, householdId, "Frango", "frango", "3", "1", "kg",
                        "Carnes", PantryLocation.FREEZER, 3, now.minus(16, ChronoUnit.DAYS)));

        mongoTemplate.insert(items, PantryItem.class);
    }

    private PantryItem pantry(
            User user,
            String householdId,
            String name,
            String normalizedName,
            String quantity,
            String minimum,
            String unit,
            String category,
            PantryLocation location,
            int purchaseCount,
            Instant lastPurchasedAt) {
        PantryItem item = new PantryItem();
        item.setOwnerId(user.getId());
        item.setHouseholdId(householdId);
        item.setName(name);
        item.setNormalizedName(normalizedName);
        item.setQuantity(new BigDecimal(quantity));
        item.setMinQuantity(new BigDecimal(minimum));
        item.setUnit(unit);
        item.setCategory(category);
        item.setLocation(location);
        item.setPurchaseCount(purchaseCount);
        item.setFirstPurchasedAt(lastPurchasedAt.minus(120, ChronoUnit.DAYS));
        item.setLastPurchasedAt(lastPurchasedAt);
        item.setStatus(PantryStatusCalculator.of(
                item.getQuantity(),
                item.getMinQuantity()));
        item.setCreatedAt(lastPurchasedAt.minus(150, ChronoUnit.DAYS));
        item.setUpdatedAt(lastPurchasedAt);
        return item;
    }

    private void insertPurchases(User user, String householdId, Instant now) {
        List<Purchase> purchases = List.of(
                purchase(user, householdId, now.minus(170, ChronoUnit.DAYS),
                        "Compra mensal", List.of(
                                purchasedItem("Arroz", "arroz", "5", "kg", "Mercearia", "24.00"),
                                purchasedItem("Café", "cafe", "1", "pacote", "Mercearia", "18.00"),
                                purchasedItem("Leite", "leite", "6", "l", "Laticínios", "5.50"))),
                purchase(user, householdId, now.minus(149, ChronoUnit.DAYS),
                        "Compra semanal", List.of(
                                purchasedItem("Feijão", "feijao", "2", "kg", "Mercearia", "8.50"),
                                purchasedItem("Café", "cafe", "1", "pacote", "Mercearia", "18.50"),
                                purchasedItem("Detergente", "detergente", "2", "un", "Limpeza", "3.00"))),
                purchase(user, householdId, now.minus(128, ChronoUnit.DAYS),
                        "Compra mensal", List.of(
                                purchasedItem("Arroz", "arroz", "5", "kg", "Mercearia", "25.00"),
                                purchasedItem("Macarrão", "macarrao", "3", "pacote", "Mercearia", "6.00"),
                                purchasedItem("Café", "cafe", "1", "pacote", "Mercearia", "19.00"))),
                purchase(user, householdId, now.minus(107, ChronoUnit.DAYS),
                        "Compra semanal", List.of(
                                purchasedItem("Arroz", "arroz", "3", "kg", "Mercearia", "25.50"),
                                purchasedItem("Queijo", "queijo", "2", "un", "Laticínios", "22.00"),
                                purchasedItem("Leite", "leite", "5", "l", "Laticínios", "5.75"))),
                purchase(user, householdId, now.minus(86, ChronoUnit.DAYS),
                        "Compra mensal", List.of(
                                purchasedItem("Café", "cafe", "1", "pacote", "Mercearia", "19.50"),
                                purchasedItem("Frango", "frango", "2", "kg", "Carnes", "14.00"),
                                purchasedItem("Banana", "banana", "3", "kg", "Hortifruti", "6.50"))),
                purchase(user, householdId, now.minus(64, ChronoUnit.DAYS),
                        "Compra semanal", List.of(
                                purchasedItem("Café", "cafe", "1", "pacote", "Mercearia", "20.00"),
                                purchasedItem("Feijão", "feijao", "3", "kg", "Mercearia", "9.00"),
                                purchasedItem("Leite", "leite", "6", "l", "Laticínios", "5.90"))),
                purchase(user, householdId, now.minus(58, ChronoUnit.DAYS),
                        "Compra mensal", List.of(
                                purchasedItem("Arroz", "arroz", "8", "kg", "Mercearia", "26.00"),
                                purchasedItem("Óleo de soja", "oleo de soja", "2", "un", "Mercearia", "8.00"))),
                purchase(user, householdId, now.minus(43, ChronoUnit.DAYS),
                        "Compra semanal", List.of(
                                purchasedItem("Café", "cafe", "1", "pacote", "Mercearia", "20.50"),
                                purchasedItem("Banana", "banana", "4", "kg", "Hortifruti", "7.00"),
                                purchasedItem("Macarrão", "macarrao", "2", "pacote", "Mercearia", "6.50"))),
                purchase(user, householdId, now.minus(35, ChronoUnit.DAYS),
                        "Compra semanal", List.of(
                                purchasedItem("Arroz", "arroz", "6", "kg", "Mercearia", "26.50"),
                                purchasedItem("Queijo", "queijo", "1", "un", "Laticínios", "23.00"),
                                purchasedItem("Leite", "leite", "4", "l", "Laticínios", "6.00"))),
                purchase(user, householdId, now.minus(22, ChronoUnit.DAYS),
                        "Compra semanal", List.of(
                                purchasedItem("Café", "cafe", "1", "pacote", "Mercearia", "21.00"),
                                purchasedItem("Feijão", "feijao", "2", "kg", "Mercearia", "9.50"),
                                purchasedItem("Detergente", "detergente", "1", "un", "Limpeza", "3.50"))),
                purchase(user, householdId, now.minus(16, ChronoUnit.DAYS),
                        "Compra rápida", List.of(
                                purchasedItem("Arroz", "arroz", "8", "kg", "Mercearia", "27.00"),
                                purchasedItem("Frango", "frango", "3", "kg", "Carnes", "15.00"))),
                purchase(user, householdId, now.minus(5, ChronoUnit.DAYS),
                        "Compra da semana", List.of(
                                purchasedItem("Arroz", "arroz", "10", "kg", "Mercearia", "28.00"),
                                purchasedItem("Leite", "leite", "5", "l", "Laticínios", "6.20"),
                                purchasedItem("Banana", "banana", "3", "kg", "Hortifruti", "7.25"))));

        mongoTemplate.insert(purchases, Purchase.class);
    }

    private Purchase purchase(
            User user,
            String householdId,
            Instant completedAt,
            String listName,
            List<Purchase.PurchasedItem> items) {
        Purchase purchase = new Purchase();
        purchase.setOwnerId(user.getId());
        purchase.setHouseholdId(householdId);
        purchase.setListId("seed-list-" + completedAt.toEpochMilli());
        purchase.setListName(listName);
        purchase.setListType(ShoppingList.ListType.WEEKLY);
        purchase.setItems(new ArrayList<>(items));
        purchase.setItemCount(items.size());
        purchase.setCompletedAt(completedAt);
        purchase.setCreatedAt(completedAt);
        purchase.setTotal(items.stream()
                .map(Purchase.PurchasedItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        return purchase;
    }

    private Purchase.PurchasedItem purchasedItem(
            String name,
            String normalizedName,
            String quantity,
            String unit,
            String category,
            String unitPrice) {
        BigDecimal parsedQuantity = new BigDecimal(quantity);
        BigDecimal parsedPrice = new BigDecimal(unitPrice);

        Purchase.PurchasedItem item = new Purchase.PurchasedItem();
        item.setName(name);
        item.setNormalizedName(normalizedName);
        item.setQuantity(parsedQuantity);
        item.setUnit(unit);
        item.setCategory(category);
        item.setPrice(parsedPrice);
        item.setSubtotal(parsedPrice.multiply(parsedQuantity));
        return item;
    }

    private void insertLists(User user, String householdId, Instant now) {
        ShoppingList active = list(
                user,
                householdId,
                "Compra da semana",
                ShoppingList.ListType.WEEKLY,
                ShoppingList.ListStatus.ACTIVE,
                now.minus(1, ChronoUnit.DAYS),
                List.of(
                        listItem("Pão", "pao", "2", "un", "Padaria", false),
                        listItem("Sabão em pó", "sabao em po", "1", "un", "Limpeza", false)));

        ShoppingList completed = list(
                user,
                householdId,
                "Compras do mês",
                ShoppingList.ListType.MONTHLY,
                ShoppingList.ListStatus.COMPLETED,
                now.minus(5, ChronoUnit.DAYS),
                List.of(
                        listItem("Arroz", "arroz", "10", "kg", "Mercearia", true),
                        listItem("Leite", "leite", "5", "l", "Laticínios", true)));
        completed.setCompletedAt(now.minus(5, ChronoUnit.DAYS));

        ShoppingList draft = list(
                user,
                householdId,
                "Churrasco",
                ShoppingList.ListType.ONE_OFF,
                ShoppingList.ListStatus.DRAFT,
                now.minus(2, ChronoUnit.DAYS),
                List.of(
                        listItem("Carne", "carne", "2", "kg", "Carnes", false)));

        mongoTemplate.insert(List.of(active, completed, draft), ShoppingList.class);
    }

    private ShoppingList list(
            User user,
            String householdId,
            String name,
            ShoppingList.ListType type,
            ShoppingList.ListStatus status,
            Instant updatedAt,
            List<ListItem> items) {
        ShoppingList list = new ShoppingList();
        list.setOwnerId(user.getId());
        list.setHouseholdId(householdId);
        list.setName(name);
        list.setType(type);
        list.setStatus(status);
        list.setItems(new ArrayList<>(items));
        list.setCreatedAt(updatedAt.minus(2, ChronoUnit.DAYS));
        list.setUpdatedAt(updatedAt);
        return list;
    }

    private ListItem listItem(
            String name,
            String normalizedName,
            String quantity,
            String unit,
            String category,
            boolean checked) {
        ListItem item = new ListItem();
        item.setId("seed-" + normalizedName.replace(' ', '-'));
        item.setName(name);
        item.setNormalizedName(normalizedName);
        item.setQuantity(new BigDecimal(quantity));
        item.setUnit(unit);
        item.setCategory(category);
        item.setChecked(checked);
        item.setNotes("Registro gerado para testes");
        return item;
    }

    private void insertSuggestionEvent(
            User user,
            String householdId,
            Instant now) {
        Suggestion dismissed = new Suggestion();
        dismissed.setOwnerId(user.getId());
        dismissed.setHouseholdId(householdId);
        dismissed.setItemName("Detergente");
        dismissed.setNormalizedName("detergente");
        dismissed.setRule(SuggestionRule.LOW_STOCK);
        dismissed.setAction(SuggestionAction.DISMISSED);
        dismissed.setSuggestedQuantity(BigDecimal.ONE);
        dismissed.setUnit("un");
        dismissed.setCategory("Limpeza");
        dismissed.setMessage("O detergente está acabando.");
        dismissed.setReason("Sugestão recusada para testar o silêncio.");
        dismissed.setShownAt(now.minus(1, ChronoUnit.DAYS));
        dismissed.setActedAt(now.minus(1, ChronoUnit.DAYS));
        dismissed.setDismissedUntil(now.plus(6, ChronoUnit.DAYS));
        dismissed.setCreatedAt(now.minus(1, ChronoUnit.DAYS));

        mongoTemplate.insert(dismissed);
    }
}
