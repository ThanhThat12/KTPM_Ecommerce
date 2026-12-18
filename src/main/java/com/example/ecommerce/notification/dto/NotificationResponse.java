package com.example.ecommerce.notification.dto;

import com.example.ecommerce.notification.model.Notification;
import com.example.ecommerce.notification.model.NotificationChannel;
import com.example.ecommerce.notification.model.NotificationStatus;

import java.time.Instant;

public record NotificationResponse(
        String id,
        String userId,
        String recipient,
        NotificationChannel channel,
        String title,
        String content,
        boolean read,
        NotificationStatus status,
        String failureReason,
        Instant createdAt
) {
    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getUserId(),
                notification.getRecipient(),
                notification.getChannel(),
                notification.getTitle(),
                notification.getContent(),
                notification.isRead(),
                notification.getStatus(),
                notification.getFailureReason(),
                notification.getCreatedAt()
        );
    }
}
