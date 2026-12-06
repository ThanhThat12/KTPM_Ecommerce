package com.example.ecommerce.order;

import com.example.ecommerce.common.event.OrderCancelledEvent;
import com.example.ecommerce.common.event.OrderStatusChangedEvent;
import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.order.dto.OrderResponse;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * cancelOrder must reverse the payment BEFORE saving the order, so a failing refund
 * never leaves an order persisted as CANCELLED without OrderCancelledEvent (stock not restored).
 */
class OrderCancelTest {

    private OrderRepository orderRepository;
    private PaymentService paymentService;
    private ApplicationEventPublisher eventPublisher;
    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        paymentService = mock(PaymentService.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        OrderStateResolver resolver = new OrderStateResolver(List.of(
                new PendingOrderState(),
                new PaidOrderState(),
                new ShippingOrderState(),
                new DeliveredOrderState(),
                new CancelledOrderState()
        ));
        orderService = new OrderService(orderRepository, resolver, paymentService, eventPublisher);
    }

    private Order pendingOrder() {
        Order order = Order.builder()
                .userId("u1")
                .userEmail("u1@test.vn")
                .items(new ArrayList<>())
                .status(OrderStatus.PENDING)
                .paymentTransactionRef("TX-1")
                .build();
        order.setId("o1");
        when(orderRepository.findById("o1")).thenReturn(Optional.of(order));
        return order;
    }

    @Test
    void refundRunsBeforeSaveThenEventIsPublished() {
        pendingOrder();

        OrderResponse res = orderService.cancelOrder("o1", "changed my mind");

        assertEquals(OrderStatus.CANCELLED, res.status());
        InOrder order = inOrder(paymentService, orderRepository, eventPublisher);
        order.verify(paymentService).refundByOrderId("o1");
        order.verify(orderRepository).save(any(Order.class));
        order.verify(eventPublisher).publishEvent(any(OrderCancelledEvent.class));
    }

    @Test
    void failedRefundLeavesOrderUnsavedAndPublishesNoEvent() {
        pendingOrder();
        when(paymentService.refundByOrderId("o1"))
                .thenThrow(new BusinessException(ErrorCode.INVALID_PAYMENT_STATE, "gateway down"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> orderService.cancelOrder("o1", "changed my mind"));

        assertEquals(ErrorCode.INVALID_PAYMENT_STATE, ex.getErrorCode());
        verify(orderRepository, never()).save(any(Order.class));
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void deliveringCollectsPaymentBeforeSavingThenAnnounces() {
        Order order = pendingOrder();
        order.setStatus(OrderStatus.SHIPPING);

        OrderResponse res = orderService.deliverOrder("o1");

        assertEquals(OrderStatus.DELIVERED, res.status());
        InOrder inOrder = inOrder(paymentService, orderRepository, eventPublisher);
        inOrder.verify(paymentService).markCollected("o1");
        inOrder.verify(orderRepository).save(any(Order.class));
        inOrder.verify(eventPublisher).publishEvent(any(OrderStatusChangedEvent.class));
    }

    @Test
    void orderWithoutPaymentSkipsRefund() {
        Order order = pendingOrder();
        order.setPaymentTransactionRef(null);

        orderService.cancelOrder("o1", null);

        verify(paymentService, never()).refundByOrderId(any());
        verify(orderRepository).save(any(Order.class));
        verify(eventPublisher).publishEvent(any(OrderCancelledEvent.class));
    }
}
