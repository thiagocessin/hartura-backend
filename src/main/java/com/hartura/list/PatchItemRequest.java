package com.hartura.list;

import java.math.BigDecimal;

public record PatchItemRequest(String name,
        BigDecimal quantity,
        String unit,
        String category,
        Boolean checked,
        BigDecimal price,
        String notes) {
}