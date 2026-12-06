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
import com.example.ecommerce.payment.dto.GatewayPaymentResult;
import com.example.ecommerce.payment.service.factory.PaymentGatewayFactory;
import com.example.ecommerce.payment.service.sdk.MoMoSdkClient;
import com.example.ecommerce.payment.service.sdk.VnPaySdkClient;
import org.springframework.dao.DuplicateKeyException;
import com.example.ecommerce.user.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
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
        vnPayAdapter = spy(new VnPayPaymentAdapter(new VnPaySdkClient()));
        PaymentGatewayFactory factory = new PaymentGatewayFactory(
                List.of(new CodPaymentAdapter(), vnPayAdapter, new MoMoPaymentAdapter(new MoMoSdkClient())));
        service = new PaymentService(repository, factory);
    }

    // ---------- Simple Factory + Adapter ----------

    @Test
    void factoryReturnsTheAdapterForEachMethod() {
        PaymentGatewayFactory factory = new PaymentGatewayFactory(
                List.of(new CodPaymentAdapter(), new VnPayPaymentAdapter(new VnPaySdkClient()), new MoMoPaymentAdapter(new MoMoSdkClient())));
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

    @Test
    void vnPayAdapterTranslatesAmountAndResponseCode() {
        VnPaySdkClient sdk = mock(VnPaySdkClient.class);
        when(sdk.pay(anyMap())).thenReturn(Map.of(
                "vnp_ResponseCode", "24", "vnp_TransactionNo", "0", "vnp_Message", "Customer cancelled"));

        GatewayPaymentResult result = new VnPayPaymentAdapter(sdk).charge("o1", new BigDecimal("100000"));

        verify(sdk).pay(argThat(p -> "o1".equals(p.get("vnp_TxnRef")) && "10000000".equals(p.get("vnp_Amount"))));
        assertEquals(PaymentStatus.FAILED, result.status()); // any code other than "00" is a failure
    }

    @Test
    void moMoAdapterRefundsTheTransactionItCharged() {
        MoMoPaymentAdapter adapter = new MoMoPaymentAdapter(new MoMoSdkClient());
        GatewayPaymentResult charged = adapter.charge("o1", new BigDecimal("150000"));
        GatewayPaymentResult refunded = adapter.refund(charged.transactionRef(), new BigDecimal("150000"));

        assertEquals(PaymentStatus.COMPLETED, charged.status());
        assertEquals(PaymentStatus.REFUNDED, refunded.status());
        assertEquals(charged.transactionRef(), refunded.transactionRef());
    }

    @Test
    void moMoRefundOfALegacyRefFailsClearlyInsteadOfThrowing() {
        MoMoSdkClient sdk = mock(MoMoSdkClient.class);
        GatewayPaymentResult result = new MoMoPaymentAdapter(sdk).refund("MOMO-AB12CD34EF", new BigDecimal("150000"));

        assertEquals(PaymentStatus.FAILED, result.status());
        verify(sdk, never()).refund(anyLong(), anyLong());
    }

    @Test
    void legacyMoMoRefKeepsThePaymentCompletedWithAPaymentError() {
        Payment legacy = payment(PaymentStatus.COMPLETED, PaymentMethod.MOMO);
        legacy.setTransactionRef("MOMO-AB12CD34EF");
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(legacy));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.refundByOrderId("o1"));
        assertEquals(ErrorCode.PAYMENT_FAILED, ex.getErrorCode());
        assertEquals(PaymentStatus.COMPLETED, legacy.getStatus());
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
    void rejectsNegativeAmount() {
        assertThrows(BusinessException.class, () ->
                service.processPayment(new PaymentRequest("o1", "u1", new BigDecimal("-5"), PaymentMethod.COD)));
    }

    @Test
    void zeroTotalIsCompletedWithoutCallingTheGateway() {
        // A fixed voucher >= subtotal makes the final total 0 (shipping is free at 0 too).
        when(repository.findByOrderId("o1")).thenReturn(Optional.empty());
        PaymentResponse res = service.processPayment(new PaymentRequest("o1", "u1", BigDecimal.ZERO, PaymentMethod.VNPAY));
        assertEquals(PaymentStatus.COMPLETED, res.status());
        assertEquals("FREE-o1", res.transactionRef()); // non-null: the order module still refunds/collects it
        verify(vnPayAdapter, never()).charge(any(), any());
    }

    @Test
    void zeroTotalPaymentIsRefundedWithoutCallingTheGateway() {
        Payment free = payment(PaymentStatus.COMPLETED, PaymentMethod.MOMO);
        free.setAmount(BigDecimal.ZERO);
        free.setTransactionRef("FREE-o1"); // not a MoMo numeric id: the gateway must never see it
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(free));

        assertEquals(PaymentStatus.REFUNDED, service.refundByOrderId("o1").status());
    }

    @Test
    void rejectsSecondPaymentForSameOrder() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.COMPLETED, PaymentMethod.VNPAY)));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.processPayment(new PaymentRequest("o1", "u1", BigDecimal.TEN, PaymentMethod.VNPAY)));
        assertEquals(ErrorCode.INVALID_PAYMENT_STATE, ex.getErrorCode());
    }

    @Test
    void concurrentSecondPaymentHitsUniqueIndexAndIsRejected() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.empty());
        when(repository.save(any(Payment.class))).thenThrow(new DuplicateKeyException("orderId"));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.processPayment(new PaymentRequest("o1", "u1", BigDecimal.TEN, PaymentMethod.COD)));
        assertEquals(ErrorCode.INVALID_PAYMENT_STATE, ex.getErrorCode());
    }

    // ---------- markCollected (COD delivered) ----------

    @Test
    void codCashCollectedOnDeliveryCompletesThePayment() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.PENDING, PaymentMethod.COD)));
        assertEquals(PaymentStatus.COMPLETED, service.markCollected("o1").status());
    }

    @Test
    void prepaidPaymentIsLeftUntouchedOnDelivery() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.COMPLETED, PaymentMethod.VNPAY)));
        assertEquals(PaymentStatus.COMPLETED, service.markCollected("o1").status());
        verify(repository, never()).save(any(Payment.class));
    }

    @Test
    void cancelledPaymentCannotBeCollected() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.CANCELLED, PaymentMethod.COD)));
        BusinessException ex = assertThrows(BusinessException.class, () -> service.markCollected("o1"));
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
    void refundRejectedByGatewayKeepsPaymentCompleted() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.COMPLETED, PaymentMethod.VNPAY)));
        doReturn(new GatewayPaymentResult(PaymentStatus.FAILED, "REF-1", "VNPay: rejected"))
                .when(vnPayAdapter).refund(any(), any());

        BusinessException ex = assertThrows(BusinessException.class, () -> service.refundByOrderId("o1"));
        assertEquals(ErrorCode.PAYMENT_FAILED, ex.getErrorCode());
        verify(repository, never()).save(any(Payment.class));
    }

    @Test
    void refundingAgainIsANoOpSoACancelRetryIsNotBlocked() {
        // cancelOrder refunds, then the order save fails: the retry must succeed without a second refund.
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.REFUNDED, PaymentMethod.VNPAY)));
        assertEquals(PaymentStatus.REFUNDED, service.refundByOrderId("o1").status());
        verify(vnPayAdapter, never()).refund(any(), any());
        verify(repository, never()).save(any(Payment.class));
    }

    @Test
    void voidingAgainIsANoOp() {
        when(repository.findByOrderId("o1")).thenReturn(Optional.of(payment(PaymentStatus.CANCELLED, PaymentMethod.COD)));
        assertEquals(PaymentStatus.CANCELLED, service.refundByOrderId("o1").status());
        verify(repository, never()).save(any(Payment.class));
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
