package com.example.ecommerce.payment.service;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.payment.dto.GatewayPaymentResult;
import com.example.ecommerce.payment.dto.PaymentRequest;
import com.example.ecommerce.payment.dto.PaymentResponse;
import com.example.ecommerce.payment.model.Payment;
import com.example.ecommerce.payment.model.PaymentMethod;
import com.example.ecommerce.payment.model.PaymentStatus;
import com.example.ecommerce.payment.repository.PaymentRepository;
import com.example.ecommerce.payment.service.factory.PaymentGatewayFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * processPayment, assertOrderCanBePaid, markCollected and refundByOrderId are called only by the order module
 * (CheckoutFacade, OrderService); customers can only read their own payments.
 */
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentGatewayFactory paymentGatewayFactory;

    public PaymentResponse processPayment(PaymentRequest request) {
        if (request == null || request.orderId() == null || request.userId() == null || request.method() == null
                || request.amount() == null || request.amount().signum() < 0) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "Order ID, user ID, payment method and a non-negative amount are required");
        }
        if (paymentRepository.existsByOrderId(request.orderId())) {
            throw new BusinessException(ErrorCode.INVALID_PAYMENT_STATE, "Order already has a payment");
        }

        GatewayPaymentResult result = paymentGatewayFactory.getAdapter(request.method())
                .charge(request.orderId(), request.amount());

        Payment payment = Payment.builder()
                .orderId(request.orderId())
                .userId(request.userId())
                .amount(request.amount())
                .method(request.method())
                .status(result.status())
                .transactionRef(result.transactionRef())
                .gatewayMessage(result.message())
                .build();
        return PaymentResponse.from(paymentRepository.save(payment));
    }

    /**
     * Called before an order moves PENDING -> PAID. Only a COD payment waiting for collection, or one already
     * COMPLETED, may go forward. A FAILED online charge (or a REFUNDED / CANCELLED payment) must not: the order
     * would ship and then get stuck, because markCollected refuses it on delivery.
     * An order without a payment record (created before the payment module) is not blocked.
     */
    public void assertOrderCanBePaid(String orderId) {
        paymentRepository.findByOrderId(orderId).ifPresent(payment -> {
            boolean codAwaitingCash = payment.getStatus() == PaymentStatus.PENDING && payment.getMethod() == PaymentMethod.COD;
            if (!codAwaitingCash && payment.getStatus() != PaymentStatus.COMPLETED) {
                throw new BusinessException(ErrorCode.INVALID_PAYMENT_STATE,
                        "Order cannot be marked as paid: its payment is " + payment.getStatus());
            }
        });
    }

    /** Called when the order is delivered: COD cash is collected (PENDING -> COMPLETED). */
    public PaymentResponse markCollected(String orderId) {
        Payment payment = findByOrderId(orderId);
        switch (payment.getStatus()) {
            case COMPLETED -> {
                return PaymentResponse.from(payment); // prepaid online, nothing to do
            }
            case PENDING -> {
                payment.setStatus(PaymentStatus.COMPLETED);
                payment.setGatewayMessage("Cash collected on delivery");
            }
            default -> throw invalidState("collect", payment);
        }
        return PaymentResponse.from(paymentRepository.save(payment));
    }

    /**
     * Called when the order is cancelled.
     * COMPLETED -> refund through the gateway; PENDING -> CANCELLED (no money was taken).
     * Calling it again is safe: FAILED / REFUNDED / CANCELLED are returned unchanged.
     */
    public PaymentResponse refundByOrderId(String orderId) {
        Payment payment = findByOrderId(orderId);
        switch (payment.getStatus()) {
            case FAILED, REFUNDED, CANCELLED -> {
                return PaymentResponse.from(payment);
            }
            case COMPLETED -> {
                GatewayPaymentResult result = paymentGatewayFactory.getAdapter(payment.getMethod())
                        .refund(payment.getTransactionRef(), payment.getAmount());
                if (result.status() != PaymentStatus.REFUNDED) {
                    throw new BusinessException(ErrorCode.PAYMENT_FAILED, "Refund rejected: " + result.message());
                }
                payment.setStatus(PaymentStatus.REFUNDED);
                payment.setGatewayMessage(result.message());
            }
            case PENDING -> {
                payment.setStatus(PaymentStatus.CANCELLED);
                payment.setGatewayMessage("Cancelled before collection");
            }
        }
        return PaymentResponse.from(paymentRepository.save(payment));
    }

    /**
     * Orders whose money has actually come in: prepaid charged successfully, or COD cash collected on delivery.
     * Refunded, failed, cancelled and still-pending payments are left out. Used by analytics.
     */
    public Set<String> completedOrderIds() {
        return paymentRepository.findByStatus(PaymentStatus.COMPLETED).stream()
                .map(Payment::getOrderId)
                .collect(Collectors.toUnmodifiableSet());
    }

    public PaymentResponse getByOrderId(String orderId, AuthenticatedUser currentUser) {
        Payment payment = findByOrderId(orderId);
        if (!currentUser.canAccess(payment.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot view this payment");
        }
        return PaymentResponse.from(payment);
    }

    public List<PaymentResponse> getMyPayments(String userId) {
        return paymentRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(PaymentResponse::from)
                .toList();
    }

    private Payment findByOrderId(String orderId) {
        return paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_NOT_FOUND));
    }

    private static BusinessException invalidState(String action, Payment payment) {
        return new BusinessException(ErrorCode.INVALID_PAYMENT_STATE,
                "Cannot " + action + " a payment in status " + payment.getStatus());
    }
}
