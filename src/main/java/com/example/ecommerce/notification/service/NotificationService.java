package com.example.ecommerce.notification.service;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.dto.NotificationResponse;
import com.example.ecommerce.notification.model.Notification;
import com.example.ecommerce.notification.model.NotificationStatus;
import com.example.ecommerce.notification.repository.NotificationRepository;
import com.example.ecommerce.notification.service.factory.NotificationSender;
import com.example.ecommerce.notification.service.factory.NotificationSenderFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationSenderFactory senderFactory;

    /**
     * Saves a notification, then delivers it through the channel picked by the Factory.
     * A failing channel does NOT throw: the record is kept with status FAILED and the reason,
     * so one broken channel (e.g. email server down) never breaks the business flow.
     */
    public NotificationResponse send(NotificationRequest request) {
        validate(request);
        NotificationSender sender = senderFactory.getSender(request.channel());

        Notification notification = notificationRepository.save(Notification.builder()
                .userId(request.userId())
                .recipient(request.recipient())
                .channel(request.channel())
                .title(request.title())
                .content(request.content())
                .read(false)
                .status(NotificationStatus.PENDING)
                .build());

        try {
            sender.send(notification);
            notification.setStatus(NotificationStatus.SENT);
        } catch (RuntimeException ex) {
            log.warn("Notification {} via {} failed: {}", notification.getId(), request.channel(), ex.getMessage());
            notification.setStatus(NotificationStatus.FAILED);
            notification.setFailureReason(ex.getMessage());
        }
        return NotificationResponse.from(notificationRepository.save(notification));
    }

    /** Owner or ADMIN only. */
    public List<NotificationResponse> getByUserId(String userId, AuthenticatedUser currentUser) {
        if (!currentUser.canAccess(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot view notifications of another user");
        }
        return notificationRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    public long countUnread(AuthenticatedUser currentUser) {
        return notificationRepository.countByUserIdAndReadFalse(currentUser.getUserId());
    }

    /** Only the owner can mark a notification as read. */
    public NotificationResponse markAsRead(String notificationId, AuthenticatedUser currentUser) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND));
        if (!currentUser.getUserId().equals(notification.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot modify this notification");
        }
        notification.setRead(true);
        return NotificationResponse.from(notificationRepository.save(notification));
    }

    /** Marks every unread notification of the current user as read and returns how many were updated. */
    public int markAllAsRead(AuthenticatedUser currentUser) {
        List<Notification> unread = notificationRepository.findByUserIdAndReadFalse(currentUser.getUserId());
        unread.forEach(n -> n.setRead(true));
        notificationRepository.saveAll(unread);
        return unread.size();
    }

    private void validate(NotificationRequest request) {
        if (request == null || request.userId() == null || request.channel() == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "User ID and notification channel are required");
        }
        if (request.title() == null || request.title().isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Notification title is required");
        }
    }
}
