package com.example.ecommerce.notification.service.factory;

import com.example.ecommerce.notification.model.Notification;
import com.example.ecommerce.notification.model.NotificationChannel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * SMS channel (simulated). Added without touching NotificationService or NotificationSenderFactory:
 * the factory discovers every NotificationSender bean automatically (Open/Closed Principle).
 */
@Slf4j
@Component
public class SmsNotificationSender implements NotificationSender {

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.SMS;
    }

    @Override
    public void send(Notification notification) {
        if (notification.getRecipient() == null || notification.getRecipient().isBlank()) {
            throw new IllegalArgumentException("SMS recipient phone number is required");
        }
        log.info("[SMS] To: {} | Message: {} - {}",
                notification.getRecipient(), notification.getTitle(), notification.getContent());
    }
}
