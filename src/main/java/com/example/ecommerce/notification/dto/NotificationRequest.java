package com.example.ecommerce.notification.dto;

import com.example.ecommerce.notification.model.NotificationChannel;

/**
 * There is no recipient field on purpose: the address comes from the user's profile (email for EMAIL,
 * phone for SMS), so nobody can use this API to send mail or SMS to an arbitrary address.
 */
public record NotificationRequest(
        String userId,
        NotificationChannel channel,
        String title,
        String content
) {
}
