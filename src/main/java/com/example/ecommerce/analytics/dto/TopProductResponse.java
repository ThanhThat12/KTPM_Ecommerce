package com.example.ecommerce.analytics.dto;

import java.math.BigDecimal;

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
