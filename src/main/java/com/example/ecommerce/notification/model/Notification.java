package com.example.ecommerce.notification.model;

import com.example.ecommerce.common.model.BaseDocument;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
/** Matches the inbox query (userId + channel, newest first). Takes effect when Mongo auto-index creation is enabled. */
@CompoundIndex(name = "user_channel_created", def = "{'userId': 1, 'channel': 1, 'createdAt': -1}")
@Document(collection = "notifications")
public class Notification extends BaseDocument {

    private String userId;

    /** Email address for EMAIL, phone number for SMS, userId for IN_APP. */
    private String recipient;

    private NotificationChannel channel;

    private String title;

    private String content;

    @Builder.Default
    private boolean read = false;

    private NotificationStatus status;

    /** Set only when status is FAILED. */
    private String failureReason;
}
