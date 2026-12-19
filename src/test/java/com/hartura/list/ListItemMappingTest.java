package com.hartura.list;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

class ListItemMappingTest {

    @Test
    void preparaIdsAusentesSemAlterarOsExistentes() {
        ListItem existing = new ListItem();
        existing.setId("existing");
        ListItem missing = new ListItem();
        ListItem blank = new ListItem();
        blank.setId(" ");
        ShoppingList list = new ShoppingList();
        list.getItems().addAll(List.of(existing, missing, blank));

        ListItemIdCallback callback = new ListItemIdCallback();
        callback.onBeforeConvert(list, "lists");
        String generated = missing.getId();
        callback.onBeforeConvert(list, "lists");

        assertEquals("existing", existing.getId());
        assertEquals(generated, missing.getId());
        assertTrue(generated != null && !generated.isBlank());
        assertTrue(blank.getId() != null && !blank.getId().isBlank());
        assertNotEquals(generated, blank.getId());
    }

    @Test
    void rejeitaIdsDuplicadosAntesDeSalvar() {
        ListItem first = new ListItem();
        first.setId("duplicate");
        ListItem second = new ListItem();
        second.setId("duplicate");
        ShoppingList list = new ShoppingList();
        list.getItems().addAll(List.of(first, second));

        assertThrows(IllegalStateException.class, () -> new ListItemIdCallback().onBeforeConvert(list, "lists"));
    }

    @Test
    void itemMantemIdAoGravarELerLista() throws Exception {
        MongoCustomConversions conversions = MongoCustomConversions.create(adapter -> {});
        MongoMappingContext context = new MongoMappingContext();
        context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        context.setInitialEntitySet(Set.of(ShoppingList.class));
        context.afterPropertiesSet();
        MappingMongoConverter converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();

        ListItem item = new ListItem();
        item.setId("item-1");
        item.setName("Arroz");
        ShoppingList list = new ShoppingList();
        list.getItems().add(item);

        Document stored = new Document();
        converter.write(list, stored);
        Document storedItem = stored.getList("items", Document.class).get(0);

        assertEquals("item-1", storedItem.getString("id"));
        assertFalse(storedItem.containsKey("_id"));
        assertEquals("item-1", converter.read(ShoppingList.class, stored).getItems().get(0).getId());
    }

    @Test
    void leIdGravadoPeloSeed() throws Exception {
        MongoCustomConversions conversions = MongoCustomConversions.create(adapter -> {});
        MongoMappingContext context = new MongoMappingContext();
        context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        context.setInitialEntitySet(Set.of(ShoppingList.class));
        context.afterPropertiesSet();
        MappingMongoConverter converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();

        Document stored = new Document("items", List.of(new Document("id", "seed-1").append("name", "Arroz")));

        assertEquals("seed-1", converter.read(ShoppingList.class, stored).getItems().get(0).getId());
    }
}
