package com.hartura.pantry;

import java.util.Map;

public record PantrySummary(long total,
        Map<String, Long> porStatus,
        Map<String, Long> porLocation,
        Map<String, Long> porCategory) {
}