package com.example.ecommerce.notification.controller;

import com.example.ecommerce.common.response.ApiResponse;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.dto.NotificationResponse;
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
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    /** ADMIN only (enforced in SecurityConfig): send a manual notification to a user. */
    @PostMapping
    public ResponseEntity<ApiResponse<NotificationResponse>> send(@RequestBody NotificationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Notification sent", notificationService.send(request)));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<List<NotificationResponse>>> getMine(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(ApiResponse.ok(notificationService.getByUserId(currentUser.getUserId(), currentUser)));
    }

    @GetMapping("/me/unread-count")
    public ResponseEntity<ApiResponse<Map<String, Long>>> countUnread(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(ApiResponse.ok(Map.of("unread", notificationService.countUnread(currentUser))));
    }

    @PatchMapping("/me/read-all")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> markAllAsRead(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        int updated = notificationService.markAllAsRead(currentUser);
        return ResponseEntity.ok(ApiResponse.ok("All notifications marked as read", Map.of("updated", updated)));
    }

    /** Kept for frontend compatibility. Owner or ADMIN only (checked in the service). */
    @GetMapping("/users/{userId}")
    public ResponseEntity<ApiResponse<List<NotificationResponse>>> getByUserId(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable String userId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(notificationService.getByUserId(userId, currentUser)));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<ApiResponse<NotificationResponse>> markAsRead(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable String id
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Marked as read", notificationService.markAsRead(id, currentUser)));
    }
}
