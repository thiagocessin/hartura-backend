package com.hartura.purchase;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;

import com.hartura.list.ListItem;
import com.hartura.list.ShoppingList;

@Service
public class PurchaseService {

    private final PurchaseRepository repository;

    public PurchaseService(PurchaseRepository repository) {
        this.repository = repository;
    }

    public Purchase registrar(ShoppingList lista,
            String ownerId,
            String householdId,
            List<ListItem> comprados) {

        Purchase purchase = new Purchase();
        purchase.setListId(lista.getId());
        purchase.setListName(lista.getName());
        purchase.setOwnerId(ownerId);
        purchase.setHouseholdId(householdId);
        purchase.setCompletedAt(Instant.now());
        purchase.setListType(lista.getType());

        BigDecimal total = BigDecimal.ZERO;

        for (ListItem item : comprados) {
            BigDecimal preco = item.getPrice();
            BigDecimal quantidade = item.getQuantity() != null ? item.getQuantity() : BigDecimal.ONE;

            BigDecimal subtotal = preco != null ? preco.multiply(quantidade) : BigDecimal.ZERO;
            total = total.add(subtotal);

            Purchase.PurchasedItem registro = new Purchase.PurchasedItem();
            registro.setName(item.getName());
            registro.setNormalizedName(item.getNormalizedName());
            registro.setQuantity(quantidade);
            registro.setUnit(item.getUnit());
            registro.setCategory(item.getCategory());
            registro.setPrice(preco);
            registro.setSubtotal(subtotal);

            purchase.getItems().add(registro);
        }

        purchase.setTotal(total);
        purchase.setItemCount(comprados.size());
        return repository.save(purchase);
    }
}