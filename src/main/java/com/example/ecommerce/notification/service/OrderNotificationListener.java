package com.example.ecommerce.notification.service;

import com.example.ecommerce.common.event.OrderCancelledEvent;
import com.example.ecommerce.common.event.OrderPlacedEvent;
import com.example.ecommerce.common.event.OrderStatusChangedEvent;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.model.NotificationChannel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Observer (subscriber): keeps the customer informed through the whole order lifecycle.
 * {@code @Async}: runs on a background thread, so a slow or failing notification never delays or breaks
 * the order request (the order and payment are already saved when the event is published).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderNotificationListener {

    private final NotificationService notificationService;

    @Async
    @EventListener
    public void onOrderPlaced(OrderPlacedEvent event) {
        notifyCustomer(event.userId(),
                "Order Confirmed #" + event.orderId(),
                "Your order totaling " + event.totalAmount() + " has been placed successfully.");
    }

    @Async
    @EventListener
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        boolean cod = "COD".equals(event.paymentMethod());
        String title;
        String content;
        switch (event.newStatus()) {
            // For COD, "pay" is the customer confirming the order: the cash is collected on delivery.
            case "PAID" -> {
                title = cod ? "COD Order Confirmed #" : "Order Paid #";
                content = cod
                        ? "Your cash-on-delivery order is confirmed. Please pay when it arrives."
                        : "We have received your payment.";
            }
            case "SHIPPING" -> {
                title = "Order Shipped #";
                content = "Your order is on its way.";
            }
            case "DELIVERED" -> {
                title = "Order Delivered #";
                content = "Your order has been delivered.";
            }
            default -> {
                title = "Order Updated #";
                content = "Your order has been updated.";
            }
        }
        notifyCustomer(event.userId(), title + event.orderId(), content);
    }

    @Async
    @EventListener
    public void onOrderCancelled(OrderCancelledEvent event) {
        notifyCustomer(event.userId(),
                "Order Cancelled #" + event.orderId(),
                "Your order has been cancelled. Reason: " + event.reason());
    }

    /** EMAIL is the sent-mail copy; IN_APP is what the notifications page shows. One failing does not stop the other. */
    private void notifyCustomer(String userId, String title, String content) {
        for (NotificationChannel channel : new NotificationChannel[]{NotificationChannel.EMAIL, NotificationChannel.IN_APP}) {
            try {
                notificationService.send(new NotificationRequest(userId, channel, title, content));
            } catch (RuntimeException ex) {
                log.error("Could not store {} notification for user {}: {}", channel, userId, title, ex);
            }
        }
    }
}
