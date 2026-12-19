package com.hartura.list;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.mongodb.core.mapping.event.BeforeConvertCallback;
import org.springframework.stereotype.Component;

@Component
class ListItemIdCallback implements BeforeConvertCallback<ShoppingList> {

    @Override
    public ShoppingList onBeforeConvert(ShoppingList list, String collection) {
        Set<String> ids = new HashSet<>();
        for (ListItem item : list.getItems()) {
            if (item == null) {
                throw new IllegalStateException("Uma lista não pode conter item nulo");
            }
            String id = item.getId();
            if (id != null && !id.isBlank() && !ids.add(id)) {
                throw new IllegalStateException("Uma lista não pode conter IDs de item duplicados");
            }
        }
        for (ListItem item : list.getItems()) {
            if (item.getId() == null || item.getId().isBlank()) {
                String id;
                do {
                    id = UUID.randomUUID().toString();
                } while (!ids.add(id));
                item.setId(id);
            }
        }
        return list;
    }
}
