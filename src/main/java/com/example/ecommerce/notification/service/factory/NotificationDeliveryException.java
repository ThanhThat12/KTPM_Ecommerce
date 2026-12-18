package com.example.ecommerce.notification.service.factory;

/**
 * Thrown by a sender for a delivery problem we describe ourselves (e.g. "User has no phone number").
 * Its message is safe to store and show to the customer; any other exception is stored as "Delivery failed".
 */
public class NotificationDeliveryException extends RuntimeException {

    public NotificationDeliveryException(String message) {
        super(message);
    }
}
