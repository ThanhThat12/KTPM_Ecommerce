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
import com.example.ecommerce.payment.service.adapter.PaymentGatewayAdapter;
import com.example.ecommerce.payment.service.factory.PaymentGatewayFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * Payment use cases.
 * <p>
 * {@link #processPayment} and {@link #refundByOrderId} are INTERNAL operations: they are only called
 * by the order module (CheckoutFacade / OrderService) and are intentionally not exposed over HTTP,
 * otherwise a customer could fabricate a COMPLETED payment or refund another customer's order.
 */
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentGatewayFactory paymentGatewayFactory;

    /** Charges an order through the gateway chosen by Factory Method + Adapter. Called by CheckoutFacade. */
    public PaymentResponse processPayment(PaymentRequest request) {
        validate(request);
        if (paymentRepository.findByOrderId(request.orderId()).isPresent()) {
            throw new BusinessException(ErrorCode.INVALID_PAYMENT_STATE, "Order already has a payment");
        }

        PaymentGatewayAdapter adapter = paymentGatewayFactory.getAdapter(request.method());
        GatewayPaymentResult result = adapter.charge(request.orderId(), request.amount());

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
     * Reverses the payment of a cancelled order. Called by OrderService.cancelOrder.
     * <ul>
     *   <li>COMPLETED -> ask the gateway to refund -> REFUNDED</li>
     *   <li>PENDING   -> nothing was collected, just void it -> CANCELLED (no gateway call)</li>
     *   <li>FAILED    -> no money was collected, nothing to reverse: returned unchanged (no-op)</li>
     *   <li>REFUNDED / CANCELLED -> rejected, prevents double refunds</li>
     * </ul>
     */
    public PaymentResponse refundByOrderId(String orderId) {
        Payment payment = findEntityByOrderId(orderId);

        switch (payment.getStatus()) {
            case FAILED -> {
                // The charge never went through, so cancelling the order must not fail because of it.
                return PaymentResponse.from(payment);
            }
            case COMPLETED -> {
                PaymentGatewayAdapter adapter = paymentGatewayFactory.getAdapter(payment.getMethod());
                GatewayPaymentResult result = adapter.refund(payment.getTransactionRef(), payment.getAmount());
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

    /** Owner or ADMIN only. */
    public PaymentResponse getByOrderId(String orderId, AuthenticatedUser currentUser) {
        Payment payment = findEntityByOrderId(orderId);
        if (!currentUser.canAccess(payment.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot view this payment");
        }
        return PaymentResponse.from(payment);
    }

    /** Owner or ADMIN only. */
    public List<PaymentResponse> getByUserId(String userId, AuthenticatedUser currentUser) {
        if (!currentUser.canAccess(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot view payments of another user");
        }
        return paymentRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(PaymentResponse::from)
                .toList();
    }

    private Payment findEntityByOrderId(String orderId) {
        return paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_NOT_FOUND));
    }

    private void validate(PaymentRequest request) {
        if (request == null || request.orderId() == null || request.userId() == null || request.method() == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Order ID, user ID and payment method are required");
        }
        if (request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Payment amount must be greater than 0");
        }
    }
}
