package com.hartura.history;

import java.util.List;

import com.hartura.purchase.Purchase;

public record HistoryPage(List<Purchase> purchases, String nextCursor, boolean hasMore) {
}