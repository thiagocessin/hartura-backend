package com.hartura.history;

import java.util.List;

import com.hartura.purchase.Purchase;

public record HistoryPage(List<Purchase> items, String nextCursor, boolean hasMore) {
}