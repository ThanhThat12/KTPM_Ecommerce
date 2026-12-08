package com.example.ecommerce.payment;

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
import com.example.ecommerce.payment.service.PaymentService;
import com.example.ecommerce.payment.service.adapter.CodPaymentAdapter;
import com.example.ecommerce.payment.service.adapter.MoMoPaymentAdapter;
import com.example.ecommerce.payment.service.adapter.PaymentGatewayAdapter;
import com.example.ecommerce.payment.service.adapter.VnPayPaymentAdapter;
import com.example.ecommerce.payment.service.factory.PaymentGatewayFactory;
import com.example.ecommerce.payment.service.sdk.MoMoSdkClient;
import com.example.ecommerce.payment.service.sdk.VnPaySdkClient;
import com.example.ecommerce.user.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Real adapters and factory (they only simulate the gateways), mocked repository. */
class PaymentServiceTest {

    private static final BigDecimal AMOUNT = new BigDecimal("150000");

    private PaymentRepository repository;
    private PaymentService service;

    @BeforeEach
    void setUp() {
        repository = mock(PaymentRepository.class);
        when(repository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        List<PaymentGatewayAdapter> adapters = List.of(
                new CodPaymentAdapter(),
                new VnPayPaymentAdapter(new VnPaySdkClient()),
                new MoMoPaymentAdapter(new MoMoSdkClient()));
        service = new PaymentService(repository, new PaymentGatewayFactory(adapters));
    }

    // ---- processPayment ----

    @Test
    void codStaysPendingUntilDelivery() {
        PaymentResponse payment = service.processPayment(request(PaymentMethod.COD));

        assertEquals(PaymentStatus.PENDING, payment.status());
    }

    @Test
    void onlineGatewaysCompleteImmediately() {
        assertEquals(PaymentStatus.COMPLETED, service.processPayment(request(PaymentMethod.VNPAY)).status());
        assertEquals(PaymentStatus.COMPLETED, service.processPayment(request(PaymentMethod.MOMO)).status());
    }

    @Test
    void rejectsSecondPaymentForSameOrder() {
        when(repository.existsByOrderId("o1")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.processPayment(request(PaymentMethod.VNPAY)));
        assertEquals(ErrorCode.INVALID_PAYMENT_STATE, ex.getErrorCode());
    }

    @Test
    void rejectsNegativeAmount() {
        PaymentRequest negative = new PaymentRequest("o1", "u1", new BigDecimal("-1"), PaymentMethod.COD);

        assertThrows(BusinessException.class, () -> service.processPayment(negative));
    }

    // ---- markCollected ----

    @Test
    void collectingCodCompletesIt() {
        givenPayment(PaymentMethod.COD, PaymentStatus.PENDING);

        assertEquals(PaymentStatus.COMPLETED, service.markCollected("o1").status());
    }

    @Test
    void collectingPrepaidPaymentChangesNothing() {
        givenPayment(PaymentMethod.VNPAY, PaymentStatus.COMPLETED);

        assertEquals(PaymentStatus.COMPLETED, service.markCollected("o1").status());
        verify(repository, never()).save(any());
    }

    @Test
    void cannotCollectCancelledPayment() {
        givenPayment(PaymentMethod.COD, PaymentStatus.CANCELLED);

        assertThrows(BusinessException.class, () -> service.markCollected("o1"));
    }

    // ---- refundByOrderId ----

    @Test
    void refundingCompletedPaymentGoesThroughGateway() {
        givenPayment(PaymentMethod.MOMO, PaymentStatus.COMPLETED);

        PaymentResponse refunded = service.refundByOrderId("o1");

        assertEquals(PaymentStatus.REFUNDED, refunded.status());
        assertEquals("MoMo: Refund successful.", refunded.gatewayMessage());
    }

    @Test
    void uncollectedCodIsCancelledNotRefunded() {
        givenPayment(PaymentMethod.COD, PaymentStatus.PENDING);

        assertEquals(PaymentStatus.CANCELLED, service.refundByOrderId("o1").status());
    }

    @Test
    void refundingTwiceIsSafe() {
        givenPayment(PaymentMethod.VNPAY, PaymentStatus.REFUNDED);

        assertEquals(PaymentStatus.REFUNDED, service.refundByOrderId("o1").status());
        verify(repository, never()).save(any());
    }

    @Test
    void rejectedRefundKeepsPaymentCompleted() {
        PaymentGatewayAdapter rejecting = mock(PaymentGatewayAdapter.class);
        when(rejecting.supportedMethod()).thenReturn(PaymentMethod.VNPAY);
        when(rejecting.refund(any(), any()))
                .thenReturn(new GatewayPaymentResult(PaymentStatus.FAILED, "ref", "VNPay: declined"));
        service = new PaymentService(repository, new PaymentGatewayFactory(List.of(rejecting)));
        Payment payment = givenPayment(PaymentMethod.VNPAY, PaymentStatus.COMPLETED);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.refundByOrderId("o1"));
        assertEquals(ErrorCode.PAYMENT_FAILED, ex.getErrorCode());
        assertEquals(PaymentStatus.COMPLETED, payment.getStatus());
        verify(repository, never()).save(any());
    }

    // ---- assertOrderCanBePaid ----

    @Test
    void codAwaitingCashOrCompletedPaymentCanBePaid() {
        givenPayment(PaymentMethod.COD, PaymentStatus.PENDING);
        assertDoesNotThrow(() -> service.assertOrderCanBePaid("o1"));

        givenPayment(PaymentMethod.VNPAY, PaymentStatus.COMPLETED);
        assertDoesNotThrow(() -> service.assertOrderCanBePaid("o1"));
    }

    @Test
    void failedRefundedOrCancelledPaymentBlocksPay() {
        for (PaymentStatus status : List.of(PaymentStatus.FAILED, PaymentStatus.REFUNDED, PaymentStatus.CANCELLED)) {
            givenPayment(PaymentMethod.MOMO, status);
            BusinessException ex = assertThrows(BusinessException.class, () -> service.assertOrderCanBePaid("o1"));
            assertEquals(ErrorCode.INVALID_PAYMENT_STATE, ex.getErrorCode(), status.name());
        }
    }

    @Test
    void orderWithoutPaymentRecordIsNotBlocked() {
        when(repository.findByOrderId("legacy")).thenReturn(Optional.empty());
        assertDoesNotThrow(() -> service.assertOrderCanBePaid("legacy"));
    }

    // ---- getByOrderId (IDOR) ----

    @Test
    void ownerAndAdminCanReadPayment() {
        givenPayment(PaymentMethod.COD, PaymentStatus.PENDING);

        assertEquals("o1", service.getByOrderId("o1", user("u1", UserRole.CUSTOMER)).orderId());
        assertEquals("o1", service.getByOrderId("o1", user("admin", UserRole.ADMIN)).orderId());
    }

    @Test
    void otherCustomerCannotReadPayment() {
        givenPayment(PaymentMethod.COD, PaymentStatus.PENDING);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getByOrderId("o1", user("u2", UserRole.CUSTOMER)));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    // ---- helpers ----

    private static PaymentRequest request(PaymentMethod method) {
        return new PaymentRequest("o1", "u1", AMOUNT, method);
    }

    private Payment givenPayment(PaymentMethod method, PaymentStatus status) {
        Payment payment = Payment.builder()
                .orderId("o1").userId("u1").amount(AMOUNT).method(method).status(status).transactionRef("ref-1")
                .build();
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment));
        return payment;
    }

    private static AuthenticatedUser user(String id, UserRole role) {
        return new AuthenticatedUser(id, id + "@test.com", role);
    }
}
