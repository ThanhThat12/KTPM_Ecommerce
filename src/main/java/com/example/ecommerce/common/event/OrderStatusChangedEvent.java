package com.example.ecommerce.common.event;

import java.time.Instant;

/**
 * Domain event published when an order moves forward (SHIPPING, DELIVERED).
 * Notification module listens to keep the customer informed.
 */
public record OrderStatusChangedEvent(
        String orderId,
        String userId,
        String userEmail,
        String newStatus,
        Instant occurredAt
) {
}
