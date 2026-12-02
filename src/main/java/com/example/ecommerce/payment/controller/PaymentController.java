package com.example.ecommerce.payment.controller;

import com.example.ecommerce.common.response.ApiResponse;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.payment.dto.PaymentResponse;
import com.example.ecommerce.payment.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Read-only payment API. Charging and refunding are NOT exposed here:
 * they happen inside checkout (CheckoutFacade) and order cancellation (OrderService).
 */
@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<List<PaymentResponse>>> getMyPayments(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(ApiResponse.ok(paymentService.getByUserId(currentUser.getUserId(), currentUser)));
    }

    @GetMapping("/orders/{orderId}")
    public ResponseEntity<ApiResponse<PaymentResponse>> getByOrderId(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable String orderId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(paymentService.getByOrderId(orderId, currentUser)));
    }

    @GetMapping("/users/{userId}")
    public ResponseEntity<ApiResponse<List<PaymentResponse>>> getByUserId(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable String userId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(paymentService.getByUserId(userId, currentUser)));
    }
}
