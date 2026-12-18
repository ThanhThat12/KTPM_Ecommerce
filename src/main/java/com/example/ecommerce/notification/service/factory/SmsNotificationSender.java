package com.example.ecommerce.notification.service.factory;

import com.example.ecommerce.notification.model.Notification;
import com.example.ecommerce.notification.model.NotificationChannel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Simulated SMS gateway. Added without touching the factory: it picks up every NotificationSender bean. */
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
            throw new NotificationDeliveryException("User has no phone number");
        }
        log.info("[SMS] To: {} | {}", notification.getRecipient(), notification.getTitle());
    }
}
