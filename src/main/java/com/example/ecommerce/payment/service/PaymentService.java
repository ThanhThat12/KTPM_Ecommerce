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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * Payment lifecycle: PENDING (COD) --collect--> COMPLETED --refund--> REFUNDED
 *                    PENDING --cancel--> CANCELLED
 * A zero total (e.g. a voucher covering the whole order) is COMPLETED at once, without any gateway call.
 * processPayment / markCollected / refundByOrderId are internal: called only by the order module.
 */
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentGatewayFactory paymentGatewayFactory;

    /** Ref of a zero-total payment; non-null so the order module still settles and reverses it. */
    private static final String FREE_REF_PREFIX = "FREE-";

    public PaymentResponse processPayment(PaymentRequest request) {
        validate(request);
        if (paymentRepository.findByOrderId(request.orderId()).isPresent()) {
            throw alreadyPaid();
        }
        GatewayPaymentResult result = isFree(request.amount())
                ? new GatewayPaymentResult(PaymentStatus.COMPLETED, FREE_REF_PREFIX + request.orderId(), "Nothing to charge")
                : paymentGatewayFactory.getAdapter(request.method()).charge(request.orderId(), request.amount());

        Payment payment = Payment.builder()
                .orderId(request.orderId())
                .userId(request.userId())
                .amount(request.amount())
                .method(request.method())
                .status(result.status())
                .transactionRef(result.transactionRef())
                .gatewayMessage(result.message())
                .build();
        try {
            return PaymentResponse.from(paymentRepository.save(payment));
        } catch (DuplicateKeyException ex) {
            // Two checkouts for the same order raced past the check above; the unique index stops the second.
            throw alreadyPaid();
        }
    }

    /** Cash collected on delivery: PENDING -> COMPLETED. A prepaid (COMPLETED) payment is left as is. */
    public PaymentResponse markCollected(String orderId) {
        Payment payment = findByOrderId(orderId);
        switch (payment.getStatus()) {
            case COMPLETED -> {
                return PaymentResponse.from(payment);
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
     * COMPLETED -> refunded through the gateway, PENDING -> voided (nothing was collected),
     * FAILED -> nothing to undo.
     * Idempotent: an already REFUNDED / CANCELLED payment is returned as is, with no second gateway call.
     * cancelOrder refunds before saving the order, so a retry after a failed save must not be blocked here.
     */
    public PaymentResponse refundByOrderId(String orderId) {
        Payment payment = findByOrderId(orderId);
        switch (payment.getStatus()) {
            case FAILED, REFUNDED, CANCELLED -> {
                return PaymentResponse.from(payment);
            }
            case COMPLETED -> {
                if (isFree(payment.getAmount())) {
                    // Nothing was charged, so there is nothing to send back through the gateway.
                    payment.setStatus(PaymentStatus.REFUNDED);
                    payment.setGatewayMessage("Nothing to refund");
                    return PaymentResponse.from(paymentRepository.save(payment));
                }
                GatewayPaymentResult result = paymentGatewayFactory.getAdapter(payment.getMethod())
                        .refund(payment.getTransactionRef(), payment.getAmount());
                if (result.status() != PaymentStatus.REFUNDED) {
                    // Keep the payment COMPLETED: the money has not been returned.
                    throw new BusinessException(ErrorCode.PAYMENT_FAILED, "Refund rejected: " + result.message());
                }
                payment.setStatus(PaymentStatus.REFUNDED);
                payment.setGatewayMessage(result.message());
            }
            case PENDING -> {
                payment.setStatus(PaymentStatus.CANCELLED);
                payment.setGatewayMessage("Payment voided before collection");
            }
            default -> throw invalidState("refund", payment);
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

    private static void validate(PaymentRequest request) {
        if (request == null || request.orderId() == null || request.userId() == null || request.method() == null
                || request.amount() == null || request.amount().signum() < 0) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "Order ID, user ID, payment method and a non-negative amount are required");
        }
    }

    private static boolean isFree(BigDecimal amount) {
        return amount.signum() == 0;
    }

    private static BusinessException alreadyPaid() {
        return new BusinessException(ErrorCode.INVALID_PAYMENT_STATE, "Order already has a payment");
    }

    private static BusinessException invalidState(String action, Payment payment) {
        return new BusinessException(ErrorCode.INVALID_PAYMENT_STATE,
                "Cannot " + action + " a payment in status " + payment.getStatus());
    }
}
