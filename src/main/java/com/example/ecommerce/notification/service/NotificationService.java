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

    /** Sends through the channel picked by the factory. A broken channel is recorded as FAILED, never thrown. */
    public NotificationResponse send(NotificationRequest request) {
        if (request == null || request.userId() == null || request.channel() == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "User ID and notification channel are required");
        }
        Notification notification = Notification.builder()
                .userId(request.userId())
                .recipient(request.recipient())
                .channel(request.channel())
                .title(request.title())
                .content(request.content())
                .build();
        try {
            senderFactory.getSender(request.channel()).send(notification);
            notification.setStatus(NotificationStatus.SENT);
        } catch (RuntimeException ex) {
            log.warn("{} notification to user {} failed: {}", request.channel(), request.userId(), ex.getMessage());
            notification.setStatus(NotificationStatus.FAILED);
            notification.setFailureReason(ex.getMessage());
        }
        return NotificationResponse.from(notificationRepository.save(notification));
    }

    /** The notifications page shows IN_APP only (the EMAIL copy is a sent-mail log). Owner or ADMIN. */
    public List<NotificationResponse> getByUserId(String userId, AuthenticatedUser currentUser) {
        if (!currentUser.canAccess(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot view notifications of another user");
        }
        return notificationRepository
                .findByUserIdAndChannelOrderByCreatedAtDesc(userId, NotificationChannel.IN_APP).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    /** Owner only. */
    public NotificationResponse markAsRead(String notificationId, AuthenticatedUser currentUser) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND));
        if (!currentUser.getUserId().equals(notification.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot modify this notification");
        }
        notification.setRead(true);
        return NotificationResponse.from(notificationRepository.save(notification));
    }
}
