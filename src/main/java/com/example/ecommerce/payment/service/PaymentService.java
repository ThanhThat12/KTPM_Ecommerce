package com.example.ecommerce.payment.service;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.payment.dto.GatewayPaymentResult;
import com.example.ecommerce.payment.dto.PaymentRequest;
import com.example.ecommerce.payment.dto.PaymentResponse;
import com.example.ecommerce.payment.model.Payment;
import com.example.ecommerce.payment.model.PaymentStatus;
import com.example.ecommerce.payment.repository.PaymentRepository;
import com.example.ecommerce.payment.service.factory.PaymentGatewayFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/** processPayment / refundByOrderId are internal: called only by CheckoutFacade and OrderService. */
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentGatewayFactory paymentGatewayFactory;

    public PaymentResponse processPayment(PaymentRequest request) {
        validate(request);
        if (paymentRepository.findByOrderId(request.orderId()).isPresent()) {
            throw new BusinessException(ErrorCode.INVALID_PAYMENT_STATE, "Order already has a payment");
        }
        GatewayPaymentResult result = paymentGatewayFactory.getAdapter(request.method())
                .charge(request.orderId(), request.amount());

        return PaymentResponse.from(paymentRepository.save(Payment.builder()
                .orderId(request.orderId())
                .userId(request.userId())
                .amount(request.amount())
                .method(request.method())
                .status(result.status())
                .transactionRef(result.transactionRef())
                .gatewayMessage(result.message())
                .build()));
    }

    /** COMPLETED -> refund via gateway, PENDING -> void, FAILED -> nothing to do, others -> rejected (no double refund). */
    public PaymentResponse refundByOrderId(String orderId) {
        Payment payment = findByOrderId(orderId);
        switch (payment.getStatus()) {
            case FAILED -> {
                return PaymentResponse.from(payment);
            }
            case COMPLETED -> {
                GatewayPaymentResult result = paymentGatewayFactory.getAdapter(payment.getMethod())
                        .refund(payment.getTransactionRef(), payment.getAmount());
                payment.setStatus(result.status());
                payment.setGatewayMessage(result.message());
            }
            case PENDING -> {
                payment.setStatus(PaymentStatus.CANCELLED);
                payment.setGatewayMessage("Payment voided before collection");
            }
            default -> throw new BusinessException(ErrorCode.INVALID_PAYMENT_STATE,
                    "Cannot refund a payment in status " + payment.getStatus());
        }
        return PaymentResponse.from(paymentRepository.save(payment));
    }

    /** Owner or ADMIN. */
    public PaymentResponse getByOrderId(String orderId, AuthenticatedUser currentUser) {
        Payment payment = findByOrderId(orderId);
        if (!currentUser.canAccess(payment.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot view this payment");
        }
        return PaymentResponse.from(payment);
    }

    public List<PaymentResponse> getMyPayments(AuthenticatedUser currentUser) {
        return paymentRepository.findByUserIdOrderByCreatedAtDesc(currentUser.getUserId()).stream()
                .map(PaymentResponse::from)
                .toList();
    }

    private Payment findByOrderId(String orderId) {
        return paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_NOT_FOUND));
    }

    private void validate(PaymentRequest request) {
        if (request == null || request.orderId() == null || request.userId() == null || request.method() == null
                || request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "Order ID, user ID, payment method and a positive amount are required");
        }
    }
}
