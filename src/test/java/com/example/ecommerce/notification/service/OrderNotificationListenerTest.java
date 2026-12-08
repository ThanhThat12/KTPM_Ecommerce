package com.example.ecommerce.notification.service;

import com.example.ecommerce.common.event.OrderCancelledEvent;
import com.example.ecommerce.common.event.OrderPlacedEvent;
import com.example.ecommerce.common.event.OrderStatusChangedEvent;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.model.NotificationChannel;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderNotificationListenerTest {

    private final NotificationService service = mock(NotificationService.class);
    private final OrderNotificationListener listener = new OrderNotificationListener(service);

    @Test
    void placedOrderSendsEmailAndInApp() {
        listener.onOrderPlaced(new OrderPlacedEvent("o1", "u1", "u1@test.com", new BigDecimal("150000"), List.of(), Instant.now()));

        ArgumentCaptor<NotificationRequest> sent = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(service, times(2)).send(sent.capture());
        assertEquals(List.of(NotificationChannel.EMAIL, NotificationChannel.IN_APP),
                sent.getAllValues().stream().map(NotificationRequest::channel).toList());
        assertEquals("Order Confirmed #o1", sent.getValue().title());
        assertEquals("u1", sent.getValue().userId());
    }

    @Test
    void statusChangeUsesMatchingTitle() {
        listener.onOrderStatusChanged(new OrderStatusChangedEvent("o1", "u1", "u1@test.com", "SHIPPING", "VNPAY", Instant.now()));
        listener.onOrderStatusChanged(new OrderStatusChangedEvent("o1", "u1", "u1@test.com", "DELIVERED", "VNPAY", Instant.now()));

        verify(service, times(2)).send(argThat(r -> r.title().equals("Order Shipped #o1")
                && r.content().equals("Your order is on its way.")));
        verify(service, times(2)).send(argThat(r -> r.title().equals("Order Delivered #o1")
                && r.content().equals("Your order has been delivered.")));
    }

    @Test
    void codPayIsWordedAsConfirmationNotPayment() {
        listener.onOrderStatusChanged(new OrderStatusChangedEvent("o1", "u1", "u1@test.com", "PAID", "COD", Instant.now()));
        listener.onOrderStatusChanged(new OrderStatusChangedEvent("o2", "u1", "u1@test.com", "PAID", "MOMO", Instant.now()));

        verify(service, times(2)).send(argThat(r -> r.title().equals("Order Confirmed #o1")
                && r.content().contains("Please pay when it arrives")));
        verify(service, times(2)).send(argThat(r -> r.title().equals("Order Paid #o2")
                && r.content().equals("We have received your payment.")));
    }

    @Test
    void cancelledOrderIncludesReason() {
        listener.onOrderCancelled(new OrderCancelledEvent("o1", "u1", "u1@test.com", "changed my mind", List.of(), Instant.now()));

        verify(service, times(2)).send(argThat(r -> r.content().endsWith("Reason: changed my mind")));
    }

    @Test
    void failingEmailDoesNotStopInApp() {
        when(service.send(argThat(r -> r != null && r.channel() == NotificationChannel.EMAIL)))
                .thenThrow(new IllegalStateException("db down"));

        assertDoesNotThrow(() -> listener.onOrderStatusChanged(
                new OrderStatusChangedEvent("o1", "u1", "u1@test.com", "PAID", "VNPAY", Instant.now())));

        verify(service).send(argThat(r -> r != null && r.channel() == NotificationChannel.IN_APP));
    }
}
