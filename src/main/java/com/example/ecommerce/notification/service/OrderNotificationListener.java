package com.example.ecommerce.notification.service;

import com.example.ecommerce.common.event.OrderCancelledEvent;
import com.example.ecommerce.common.event.OrderPlacedEvent;
import com.example.ecommerce.common.event.OrderStatusChangedEvent;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.model.NotificationChannel;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Observer (subscriber): keeps the customer informed through the whole order lifecycle.
 * {@code @Async}: runs on a background thread, so an error here never breaks the order request.
 */
@Component
@RequiredArgsConstructor
public class OrderNotificationListener {

    private final NotificationService notificationService;

    @Async
    @EventListener
    public void onOrderPlaced(OrderPlacedEvent event) {
        notifyCustomer(event.userId(), event.userEmail(),
                "Order Confirmed #" + event.orderId(),
                "Your order totaling " + event.totalAmount() + " has been placed successfully.");
    }

    @Async
    @EventListener
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        String title = switch (event.newStatus()) {
            case "SHIPPING" -> "Order Shipped #";
            case "DELIVERED" -> "Order Delivered #";
            default -> "Order Updated #";
        };
        notifyCustomer(event.userId(), event.userEmail(),
                title + event.orderId(),
                "Your order is now " + event.newStatus() + ".");
    }

    @Async
    @EventListener
    public void onOrderCancelled(OrderCancelledEvent event) {
        notifyCustomer(event.userId(), event.userEmail(),
                "Order Cancelled #" + event.orderId(),
                "Your order has been cancelled. Reason: " + event.reason());
    }

    /** EMAIL is the sent-mail copy; IN_APP is what the notifications page shows. */
    private void notifyCustomer(String userId, String email, String title, String content) {
        notificationService.send(new NotificationRequest(userId, email, NotificationChannel.EMAIL, title, content));
        notificationService.send(new NotificationRequest(userId, userId, NotificationChannel.IN_APP, title, content));
    }
}
