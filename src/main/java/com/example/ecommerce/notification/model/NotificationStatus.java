package com.example.ecommerce.notification.model;

/**
 * Delivery status of a notification.
 * PENDING: saved, not sent yet. SENT: the channel sender succeeded. FAILED: the sender threw an error.
 */
public enum NotificationStatus {
    PENDING,
    SENT,
    FAILED
}
