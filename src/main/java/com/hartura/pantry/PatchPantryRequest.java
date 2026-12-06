package com.hartura.pantry;

import java.math.BigDecimal;

public record PatchPantryRequest(String name,
                BigDecimal quantity,
                String unit,
                String category,
                PantryLocation location,
                BigDecimal minQuantity) {
}