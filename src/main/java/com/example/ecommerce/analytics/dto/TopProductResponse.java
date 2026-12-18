package com.example.ecommerce.analytics.dto;

import java.math.BigDecimal;

/**
 * One product's sales across the orders counted as sales (same orders as the revenue report).
 * totalRevenue is the line amount, unit price x quantity, before order-level discounts (vouchers) and shipping.
 * It is not a share of the revenue report's totalRevenue, which sums each order's final total.
 */
public record TopProductResponse(
        String productId,
        String productName,
        long totalUnitsSold,
        BigDecimal totalRevenue
) {
    /** Adds the sales of the same product from another order line. */
    public TopProductResponse plus(TopProductResponse other) {
        return new TopProductResponse(productId, productName,
                totalUnitsSold + other.totalUnitsSold, totalRevenue.add(other.totalRevenue));
    }
}
