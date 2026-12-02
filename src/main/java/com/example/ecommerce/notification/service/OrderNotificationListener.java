package com.example.ecommerce.notification.service;

import com.example.ecommerce.common.event.OrderCancelledEvent;
import com.example.ecommerce.common.event.OrderPlacedEvent;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.model.NotificationChannel;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Observer (subscriber): notifies the customer when an order is placed or cancelled.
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
    public void onOrderCancelled(OrderCancelledEvent event) {
        notifyCustomer(event.userId(), event.userEmail(),
                "Order Cancelled #" + event.orderId(),
                "Your order has been cancelled. Reason: " + event.reason());
    }

    private void notifyCustomer(String userId, String email, String title, String content) {
        notificationService.send(new NotificationRequest(userId, email, NotificationChannel.EMAIL, title, content));
        notificationService.send(new NotificationRequest(userId, userId, NotificationChannel.IN_APP, title, content));
    }
}
