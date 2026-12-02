package com.example.ecommerce.notification.service;

import com.example.ecommerce.common.event.OrderCancelledEvent;
import com.example.ecommerce.common.event.OrderPlacedEvent;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.model.NotificationChannel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Observer Pattern subscriber: sends order confirmation and cancellation notifications.
 * <p>
 * {@code @Async}: runs on a background thread, so the checkout / cancel HTTP request returns
 * without waiting for email delivery. Every send is wrapped in try/catch: a notification problem
 * must never affect an order that has already been saved.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderNotificationListener {

    private final NotificationService notificationService;

    @Async
    @EventListener
    public void onOrderPlaced(OrderPlacedEvent event) {
        String title = "Order Confirmed #" + event.orderId();
        String content = "Your order totaling " + event.totalAmount() + " has been placed successfully.";
        notifyAllChannels(event.userId(), event.userEmail(), title, content);
    }

    @Async
    @EventListener
    public void onOrderCancelled(OrderCancelledEvent event) {
        String title = "Order Cancelled #" + event.orderId();
        String content = "Your order has been cancelled. Reason: " + event.reason();
        notifyAllChannels(event.userId(), event.userEmail(), title, content);
    }

    private void notifyAllChannels(String userId, String email, String title, String content) {
        safeSend(new NotificationRequest(userId, email, NotificationChannel.EMAIL, title, content));
        safeSend(new NotificationRequest(userId, userId, NotificationChannel.IN_APP, title, content));
    }

    private void safeSend(NotificationRequest request) {
        try {
            notificationService.send(request);
        } catch (RuntimeException ex) {
            log.error("Could not create {} notification for user {}: {}",
                    request.channel(), request.userId(), ex.getMessage());
        }
    }
}
