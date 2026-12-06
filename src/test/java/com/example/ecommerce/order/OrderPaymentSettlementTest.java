package com.example.ecommerce.order;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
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

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** OrderService settles the payment before it saves the order. */
class OrderPaymentSettlementTest {

    private OrderRepository orderRepository;
    private PaymentService paymentService;
    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        paymentService = mock(PaymentService.class);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        OrderStateResolver resolver = new OrderStateResolver(List.of(
                new PendingOrderState(), new PaidOrderState(), new ShippingOrderState(),
                new DeliveredOrderState(), new CancelledOrderState()));
        orderService = new OrderService(orderRepository, resolver, paymentService, mock(ApplicationEventPublisher.class));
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

        orderService.cancelOrder("o1", "changed my mind");

        InOrder inOrder = inOrder(paymentService, orderRepository);
        inOrder.verify(paymentService).refundByOrderId("o1");
        inOrder.verify(orderRepository).save(order);
    }

    @Test
    void rejectedRefundLeavesOrderUnsaved() {
        givenOrder(OrderStatus.PAID);
        when(paymentService.refundByOrderId("o1")).thenThrow(new BusinessException(ErrorCode.PAYMENT_FAILED));

        assertThrows(BusinessException.class, () -> orderService.cancelOrder("o1", null));
        verify(orderRepository, never()).save(any());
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
