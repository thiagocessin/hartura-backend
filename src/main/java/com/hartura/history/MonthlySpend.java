package com.hartura.history;

import java.math.BigDecimal;

public record MonthlySpend(String month, BigDecimal total, int purchases) {
}