package com.example.ecommerce.notification.service;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.dto.NotificationResponse;
import com.example.ecommerce.notification.model.Notification;
import com.example.ecommerce.notification.model.NotificationChannel;
import com.example.ecommerce.notification.model.NotificationStatus;
import com.example.ecommerce.notification.repository.NotificationRepository;
import com.example.ecommerce.notification.service.factory.NotificationDeliveryException;
import com.example.ecommerce.notification.service.factory.NotificationSenderFactory;
import com.example.ecommerce.user.model.User;
import com.example.ecommerce.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    static final int MAX_TITLE_LENGTH = 200;
    static final int MAX_CONTENT_LENGTH = 2000;
    static final int MAX_FAILURE_REASON_LENGTH = 500;
    static final String GENERIC_FAILURE_REASON = "Delivery failed";

    private final NotificationRepository notificationRepository;
    private final NotificationSenderFactory senderFactory;
    private final UserService userService;

    /**
     * Sends through the channel picked by the factory. A broken channel is recorded as FAILED, never thrown,
     * so the caller always gets the stored notification back and can read its status.
     */
    public NotificationResponse send(NotificationRequest request) {
        validate(request);
        User user = userService.getEntityById(request.userId()); // 404 instead of a notification nobody can read

        Notification notification = Notification.builder()
                .userId(user.getId())
                .recipient(recipientOf(user, request.channel()))
                .channel(request.channel())
                .title(request.title().strip())
                .content(request.content().strip())
                .build();
        try {
            senderFactory.getSender(request.channel()).send(notification);
            notification.setStatus(NotificationStatus.SENT);
        } catch (RuntimeException ex) {
            log.warn("{} notification to user {} failed", request.channel(), user.getId(), ex);
            notification.setStatus(NotificationStatus.FAILED);
            notification.setFailureReason(failureReasonOf(ex));
        }
        return NotificationResponse.from(notificationRepository.save(notification));
    }

    /** The notifications page shows IN_APP only (EMAIL / SMS copies are a sent log). Owner or ADMIN. */
    public List<NotificationResponse> getByUserId(String userId, AuthenticatedUser currentUser) {
        if (!currentUser.canAccess(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot view another user's notifications");
        }
        return notificationRepository
                .findByUserIdAndChannelOrderByCreatedAtDesc(userId, NotificationChannel.IN_APP).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    /** Owner only: "read" is the recipient's own state, an ADMIN marking it would hide it from the user. */
    public NotificationResponse markAsRead(String notificationId, AuthenticatedUser currentUser) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND));
        if (!currentUser.getUserId().equals(notification.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot modify this notification");
        }
        if (notification.isRead()) {
            return NotificationResponse.from(notification);
        }
        notification.setRead(true);
        return NotificationResponse.from(notificationRepository.save(notification));
    }

    private static void validate(NotificationRequest request) {
        if (request == null || request.userId() == null || request.channel() == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "User ID and notification channel are required");
        }
        requireText(request.title(), "Title", MAX_TITLE_LENGTH);
        requireText(request.content(), "Content", MAX_CONTENT_LENGTH);
    }

    private static void requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, field + " must not be empty");
        }
        if (value.strip().length() > maxLength) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, field + " must be at most " + maxLength + " characters");
        }
    }

    /** IN_APP goes to the user's own inbox; EMAIL / SMS go to the address in the user's profile. */
    private static String recipientOf(User user, NotificationChannel channel) {
        return switch (channel) {
            case IN_APP -> user.getId();
            case EMAIL -> user.getEmail();
            case SMS -> user.getPhone();
        };
    }

    /**
     * The reason is stored and shown in the customer's inbox, so only messages we wrote ourselves are kept.
     * Anything else (driver, network, library errors) becomes a generic text; the details are in the WARN log.
     */
    private static String failureReasonOf(RuntimeException ex) {
        if (ex instanceof NotificationDeliveryException && ex.getMessage() != null && !ex.getMessage().isBlank()) {
            return truncate(ex.getMessage(), MAX_FAILURE_REASON_LENGTH);
        }
        return GENERIC_FAILURE_REASON;
    }

    private static String truncate(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }
}
