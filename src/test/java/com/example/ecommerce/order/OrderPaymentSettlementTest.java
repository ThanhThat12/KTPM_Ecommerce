package com.example.ecommerce.order;

import com.example.ecommerce.common.event.OrderStatusChangedEvent;
import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.order.model.Order;
import com.example.ecommerce.order.model.OrderStatus;
import com.example.ecommerce.order.repository.OrderRepository;
import com.example.ecommerce.order.service.OrderService;
import com.example.ecommerce.order.service.state.CancelledOrderState;
import com.example.ecommerce.order.service.state.DeliveredOrderState;
import com.example.ecommerce.order.service.state.OrderStateResolver;
import com.example.ecommerce.order.service.state.PaidOrderState;
import com.example.ecommerce.order.service.state.PendingOrderState;
import com.example.ecommerce.order.service.state.ShippingOrderState;
import com.example.ecommerce.payment.service.PaymentService;
import com.example.ecommerce.user.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** OrderService: payment is settled before the order is saved, and only the owner or an ADMIN can act on an order. */
class OrderPaymentSettlementTest {

    private static final AuthenticatedUser OWNER = new AuthenticatedUser("u1", "u1@test.com", UserRole.CUSTOMER);
    private static final AuthenticatedUser OTHER = new AuthenticatedUser("u2", "u2@test.com", UserRole.CUSTOMER);
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser("admin", "admin@test.com", UserRole.ADMIN);

    private OrderRepository orderRepository;
    private PaymentService paymentService;
    private OrderService orderService;
    private ApplicationEventPublisher eventPublisher;

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        paymentService = mock(PaymentService.class);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        OrderStateResolver resolver = new OrderStateResolver(List.of(
                new PendingOrderState(), new PaidOrderState(), new ShippingOrderState(),
                new DeliveredOrderState(), new CancelledOrderState()));
        eventPublisher = mock(ApplicationEventPublisher.class);
        orderService = new OrderService(orderRepository, resolver, paymentService, eventPublisher);
    }

    @Test
    void deliveringCollectsPaymentThenSaves() {
        Order order = givenOrder(OrderStatus.SHIPPING);

        orderService.deliverOrder("o1");

        InOrder inOrder = inOrder(paymentService, orderRepository);
        inOrder.verify(paymentService).markCollected("o1");
        inOrder.verify(orderRepository).save(order);
    }

    @Test
    void cancellingRefundsThenSaves() {
        Order order = givenOrder(OrderStatus.PAID);

        orderService.cancelOrder("o1", "x".repeat(500), OWNER);

        InOrder inOrder = inOrder(paymentService, orderRepository);
        inOrder.verify(paymentService).refundByOrderId("o1");
        inOrder.verify(orderRepository).save(order);
    }

    @Test
    void oversizedCancellationReasonLeavesOrderAndPaymentUntouched() {
        Order order = givenOrder(OrderStatus.PAID);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> orderService.cancelOrder("o1", "x".repeat(501), OWNER));

        assertEquals(ErrorCode.INVALID_REQUEST, ex.getErrorCode());
        assertEquals(OrderStatus.PAID, order.getStatus());
        verify(paymentService, never()).refundByOrderId(any());
        verify(orderRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void rejectedRefundLeavesOrderUnsaved() {
        givenOrder(OrderStatus.PAID);
        when(paymentService.refundByOrderId("o1")).thenThrow(new BusinessException(ErrorCode.PAYMENT_FAILED));

        assertThrows(BusinessException.class, () -> orderService.cancelOrder("o1", null, OWNER));
        verify(orderRepository, never()).save(any());
    }

    // ---- owner or ADMIN ----

    @Test
    void otherCustomerCannotCancelSoNothingIsRefunded() {
        givenOrder(OrderStatus.PAID);

        BusinessException ex = assertThrows(BusinessException.class, () -> orderService.cancelOrder("o1", null, OTHER));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(paymentService, never()).refundByOrderId(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void adminCanCancelAnyOrder() {
        Order order = givenOrder(OrderStatus.PAID);

        orderService.cancelOrder("o1", null, ADMIN);

        verify(paymentService).refundByOrderId("o1");
        assertEquals(OrderStatus.CANCELLED, order.getStatus());
    }

    @Test
    void otherCustomerCannotMarkOrderPaid() {
        givenOrder(OrderStatus.PENDING);

        BusinessException ex = assertThrows(BusinessException.class, () -> orderService.markAsPaid("o1", OTHER));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void ownerCanMarkOwnCodOrderPaid() {
        Order order = givenOrder(OrderStatus.PENDING);

        orderService.markAsPaid("o1", OWNER);

        verify(paymentService).assertOrderCanBePaid("o1");
        assertEquals(OrderStatus.PAID, order.getStatus());
    }

    @Test
    void failedPaymentBlocksPaySoOrderCannotShip() {
        Order order = givenOrder(OrderStatus.PENDING);
        doThrow(new BusinessException(ErrorCode.INVALID_PAYMENT_STATE)).when(paymentService).assertOrderCanBePaid("o1");

        BusinessException ex = assertThrows(BusinessException.class, () -> orderService.markAsPaid("o1", OWNER));

        assertEquals(ErrorCode.INVALID_PAYMENT_STATE, ex.getErrorCode());
        verify(orderRepository, never()).save(any());
        assertEquals(OrderStatus.PENDING, order.getStatus());
    }

    @Test
    void otherCustomerCannotReadOrders() {
        givenOrder(OrderStatus.PENDING);

        assertEquals(ErrorCode.FORBIDDEN,
                assertThrows(BusinessException.class, () -> orderService.getById("o1", OTHER)).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN,
                assertThrows(BusinessException.class, () -> orderService.getByUserId("u1", OTHER)).getErrorCode());
        assertEquals("o1", orderService.getById("o1", OWNER).id());
        assertEquals("o1", orderService.getById("o1", ADMIN).id());
    }

    // ---- status-changed event (notification) ----

    @Test
    void shipDeliverAndPayAnnounceTheNewStatusAfterSaving() {
        givenOrder(OrderStatus.PAID);
        orderService.shipOrder("o1");

        InOrder inOrder = inOrder(orderRepository, eventPublisher);
        inOrder.verify(orderRepository).save(any());
        inOrder.verify(eventPublisher).publishEvent(org.mockito.ArgumentMatchers.<Object>argThat(e ->
                e instanceof OrderStatusChangedEvent ev && ev.newStatus().equals("SHIPPING") && ev.userId().equals("u1")));

        orderService.deliverOrder("o1");
        verify(eventPublisher).publishEvent(org.mockito.ArgumentMatchers.<Object>argThat(e ->
                e instanceof OrderStatusChangedEvent ev && ev.newStatus().equals("DELIVERED")));
    }

    @Test
    void failedStepAnnouncesNothing() {
        givenOrder(OrderStatus.SHIPPING);
        when(paymentService.markCollected("o1")).thenThrow(new BusinessException(ErrorCode.INVALID_PAYMENT_STATE));

        assertThrows(BusinessException.class, () -> orderService.deliverOrder("o1"));
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    private Order givenOrder(OrderStatus status) {
        Order order = Order.builder()
                .userId("u1").status(status).paymentTransactionRef("ref-1").items(List.of())
                .build();
        order.setId("o1");
        when(orderRepository.findById("o1")).thenReturn(Optional.of(order));
        return order;
    }
}
