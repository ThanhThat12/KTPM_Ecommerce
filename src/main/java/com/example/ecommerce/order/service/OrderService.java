package com.example.ecommerce.order.service;

import com.example.ecommerce.common.event.OrderCancelledEvent;
import com.example.ecommerce.common.event.OrderPlacedEvent;
import com.example.ecommerce.common.event.OrderStatusChangedEvent;
import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.order.dto.OrderResponse;
import com.example.ecommerce.order.model.Order;
import com.example.ecommerce.order.repository.OrderRepository;
import com.example.ecommerce.order.service.state.OrderStateResolver;
import com.example.ecommerce.payment.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderStateResolver stateResolver;
    private final PaymentService paymentService;
    private final ApplicationEventPublisher eventPublisher;

    public Order getEntityById(String orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
    }

    public OrderResponse getById(String orderId) {
        return OrderResponse.from(getEntityById(orderId));
    }

    public List<OrderResponse> getByUserId(String userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(OrderResponse::from)
                .toList();
    }

    public List<OrderResponse> getAll() {
        return orderRepository.findAll().stream()
                .map(OrderResponse::from)
                .toList();
    }

    public OrderResponse markAsPaid(String orderId) {
        Order order = getEntityById(orderId);
        stateResolver.resolve(order.getStatus()).pay(order);
        return OrderResponse.from(orderRepository.save(order));
    }

    public OrderResponse shipOrder(String orderId) {
        Order order = getEntityById(orderId);
        stateResolver.resolve(order.getStatus()).ship(order);
        return saveAndAnnounce(order);
    }

    public OrderResponse deliverOrder(String orderId) {
        Order order = getEntityById(orderId);
        stateResolver.resolve(order.getStatus()).deliver(order);

        // COD cash is collected at the door. Settle the payment BEFORE saving (same reason as
        // cancelOrder): if it fails, the order keeps its previous status.
        if (order.getPaymentTransactionRef() != null) {
            paymentService.markCollected(order.getId());
        }
        return saveAndAnnounce(order);
    }

    /** Persists a forward transition and tells observers (customer notification). */
    private OrderResponse saveAndAnnounce(Order order) {
        Order saved = orderRepository.save(order);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                saved.getId(),
                saved.getUserId(),
                saved.getUserEmail(),
                saved.getStatus().name(),
                Instant.now()
        ));
        return OrderResponse.from(saved);
    }

    public OrderResponse cancelOrder(String orderId, String reason) {
        Order order = getEntityById(orderId);
        String effectiveReason = (reason == null || reason.isBlank()) ? "Cancelled by user" : reason.trim();

        // 1. Validate the transition in memory only (throws if the order cannot be cancelled).
        stateResolver.resolve(order.getStatus()).cancel(order, effectiveReason);

        // 2. Reverse the payment BEFORE persisting the order: MongoDB has no transaction here,
        //    so if the refund fails the order must stay in its previous status instead of being
        //    saved as CANCELLED without OrderCancelledEvent (stock would never be restored).
        if (order.getPaymentTransactionRef() != null) {
            paymentService.refundByOrderId(order.getId());
        }

        // 3. Persist and notify observers (stock restore, notifications).
        Order saved = orderRepository.save(order);

        List<OrderPlacedEvent.OrderItemSnapshot> snapshots = saved.getItems().stream()
                .map(i -> new OrderPlacedEvent.OrderItemSnapshot(i.getProductId(), i.getQuantity()))
                .toList();

        eventPublisher.publishEvent(new OrderCancelledEvent(
                saved.getId(),
                saved.getUserId(),
                saved.getUserEmail(),
                effectiveReason,
                snapshots,
                Instant.now()
        ));

        return OrderResponse.from(saved);
    }
}
