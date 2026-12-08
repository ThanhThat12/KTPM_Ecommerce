package com.example.ecommerce.notification.controller;

import com.example.ecommerce.common.response.ApiResponse;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.dto.NotificationResponse;
import com.example.ecommerce.notification.model.NotificationStatus;
import com.example.ecommerce.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    /** ADMIN only (SecurityConfig). 201 either way: the notification is stored, its status says if it was delivered. */
    @PostMapping
    public ResponseEntity<ApiResponse<NotificationResponse>> send(@RequestBody NotificationRequest request) {
        NotificationResponse sent = notificationService.send(request);
        String message = sent.status() == NotificationStatus.SENT
                ? "Notification sent"
                : "Notification saved but delivery failed: " + sent.failureReason();
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(message, sent));
    }

    /** Owner or ADMIN. IN_APP notifications only. */
    @GetMapping("/users/{userId}")
    public ResponseEntity<ApiResponse<List<NotificationResponse>>> getByUserId(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable String userId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(notificationService.getByUserId(userId, currentUser)));
    }

    /** Owner only. */
    @PatchMapping("/{id}/read")
    public ResponseEntity<ApiResponse<NotificationResponse>> markAsRead(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable String id
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Marked as read", notificationService.markAsRead(id, currentUser)));
    }
}
