package com.example.ecommerce.payment;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.security.AuthenticatedUser;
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
import com.example.ecommerce.user.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentServiceTest {

    private PaymentRepository repository;
    private VnPayPaymentAdapter vnPayAdapter;
    private PaymentService service;

    private final AuthenticatedUser owner = new AuthenticatedUser("u1", "u1@test.vn", UserRole.CUSTOMER);
    private final AuthenticatedUser stranger = new AuthenticatedUser("u2", "u2@test.vn", UserRole.CUSTOMER);
    private final AuthenticatedUser admin = new AuthenticatedUser("a1", "admin@test.vn", UserRole.ADMIN);

    @BeforeEach
    void setUp() {
        repository = mock(PaymentRepository.class);
        when(repository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        vnPayAdapter = spy(new VnPayPaymentAdapter());
        PaymentGatewayFactory factory = new PaymentGatewayFactory(
                List.of(new CodPaymentAdapter(), vnPayAdapter, new MoMoPaymentAdapter()));
        service = new PaymentService(repository, factory);
    }

    // ---------- Factory Method + Adapter ----------

    @Test
    void factoryReturnsTheAdapterForEachMethod() {
        PaymentGatewayFactory factory = new PaymentGatewayFactory(
                List.of(new CodPaymentAdapter(), new VnPayPaymentAdapter(), new MoMoPaymentAdapter()));
        assertInstanceOf(CodPaymentAdapter.class, factory.getAdapter(PaymentMethod.COD));
        assertInstanceOf(VnPayPaymentAdapter.class, factory.getAdapter(PaymentMethod.VNPAY));
        assertInstanceOf(MoMoPaymentAdapter.class, factory.getAdapter(PaymentMethod.MOMO));
    }

    @Test
    void factoryRejectsMethodWithoutAdapter() {
        PaymentGatewayFactory onlyCod = new PaymentGatewayFactory(List.<PaymentGatewayAdapter>of(new CodPaymentAdapter()));
        BusinessException ex = assertThrows(BusinessException.class, () -> onlyCod.getAdapter(PaymentMethod.MOMO));
        assertEquals(ErrorCode.UNSUPPORTED_PAYMENT_METHOD, ex.getErrorCode());
    }

    // ---------- processPayment ----------

    @Test
    void codPaymentStaysPending() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.empty());
        PaymentResponse res = service.processPayment(new PaymentRequest("o1", "u1", new BigDecimal("100000"), PaymentMethod.COD));
        assertEquals(PaymentStatus.PENDING, res.status());
    }

    @Test
    void vnPayPaymentIsCompleted() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.empty());
        PaymentResponse res = service.processPayment(new PaymentRequest("o1", "u1", new BigDecimal("100000"), PaymentMethod.VNPAY));
        assertEquals(PaymentStatus.COMPLETED, res.status());
    }

    @Test
    void rejectsZeroOrNegativeAmount() {
        assertThrows(BusinessException.class, () ->
                service.processPayment(new PaymentRequest("o1", "u1", BigDecimal.ZERO, PaymentMethod.COD)));
        assertThrows(BusinessException.class, () ->
                service.processPayment(new PaymentRequest("o1", "u1", new BigDecimal("-5"), PaymentMethod.COD)));
    }

    @Test
    void rejectsSecondPaymentForSameOrder() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.COMPLETED, PaymentMethod.VNPAY)));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.processPayment(new PaymentRequest("o1", "u1", BigDecimal.TEN, PaymentMethod.VNPAY)));
        assertEquals(ErrorCode.INVALID_PAYMENT_STATE, ex.getErrorCode());
    }

    // ---------- refundByOrderId ----------

    @Test
    void completedPaymentIsRefundedThroughGateway() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.COMPLETED, PaymentMethod.VNPAY)));
        PaymentResponse res = service.refundByOrderId("o1");
        assertEquals(PaymentStatus.REFUNDED, res.status());
        verify(vnPayAdapter).refund(any(), any());
    }

    @Test
    void pendingCodPaymentIsVoidedWithoutGatewayCall() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.PENDING, PaymentMethod.COD)));
        PaymentResponse res = service.refundByOrderId("o1");
        assertEquals(PaymentStatus.CANCELLED, res.status());
    }

    @Test
    void failedPaymentIsNoOpSoOrderCanStillBeCancelled() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.FAILED, PaymentMethod.VNPAY)));
        PaymentResponse res = service.refundByOrderId("o1");
        assertEquals(PaymentStatus.FAILED, res.status());
        verify(vnPayAdapter, never()).refund(any(), any());
        verify(repository, never()).save(any(Payment.class));
    }

    @Test
    void cannotRefundTwice() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.REFUNDED, PaymentMethod.VNPAY)));
        BusinessException ex = assertThrows(BusinessException.class, () -> service.refundByOrderId("o1"));
        assertEquals(ErrorCode.INVALID_PAYMENT_STATE, ex.getErrorCode());
        verify(vnPayAdapter, never()).refund(any(), any());
    }

    // ---------- ownership (IDOR) ----------

    @Test
    void ownerAndAdminCanViewPaymentButStrangerCannot() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.COMPLETED, PaymentMethod.VNPAY)));
        assertEquals("o1", service.getByOrderId("o1", owner).orderId());
        assertEquals("o1", service.getByOrderId("o1", admin).orderId());
        BusinessException ex = assertThrows(BusinessException.class, () -> service.getByOrderId("o1", stranger));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void myPaymentsAreLoadedForTheCurrentUserOnly() {
        when(repository.findByUserIdOrderByCreatedAtDesc("u2")).thenReturn(List.of());
        assertEquals(0, service.getMyPayments(stranger).size());
        verify(repository).findByUserIdOrderByCreatedAtDesc("u2");
    }

    private Payment payment(PaymentStatus status, PaymentMethod method) {
        return Payment.builder()
                .orderId("o1").userId("u1").amount(new BigDecimal("100000"))
                .method(method).status(status).transactionRef("REF-1")
                .build();
    }
}
