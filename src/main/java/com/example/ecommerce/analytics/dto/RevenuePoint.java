package com.example.ecommerce.analytics.dto;

import java.math.BigDecimal;

/** One point of the daily revenue chart. {@code date} is ISO yyyy-MM-dd. */
public record RevenuePoint(String date, long orders, BigDecimal revenue) {
}
