package com.example.ecommerce.common.event;

import java.time.Instant;

/**
 * Domain event published when an order moves forward (PAID, SHIPPING, DELIVERED).
 * Placing and cancelling have their own events. Notification module listens to keep the customer informed.
 * newStatus and paymentMethod are enum names (OrderStatus, PaymentMethod): common must not depend on other modules.
 * paymentMethod lets listeners word PAID correctly: for COD it means "confirmed", no money has been received yet.
 */
public record OrderStatusChangedEvent(
        String orderId,
        String userId,
        String userEmail,
        String newStatus,
        String paymentMethod,
        Instant occurredAt
) {
}
