package com.example.ecommerce.common.event;

import java.time.Instant;

/**
 * Domain event published when an order moves forward (PAID, SHIPPING, DELIVERED).
 * Placing and cancelling have their own events. Notification module listens to keep the customer informed.
 * newStatus is the OrderStatus name: common must not depend on the order module.
 */
public record OrderStatusChangedEvent(
        String orderId,
        String userId,
        String userEmail,
        String newStatus,
        Instant occurredAt
) {
}
