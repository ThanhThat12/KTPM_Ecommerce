package com.example.ecommerce.order.service;

import com.example.ecommerce.common.event.OrderCancelledEvent;
import com.example.ecommerce.common.event.OrderPlacedEvent;
import com.example.ecommerce.common.event.OrderStatusChangedEvent;
import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.security.AuthenticatedUser;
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

    private static final int MAX_CANCELLATION_REASON_LENGTH = 500;

    private final OrderRepository orderRepository;
    private final OrderStateResolver stateResolver;
    private final PaymentService paymentService;
    private final ApplicationEventPublisher eventPublisher;

    public Order getEntityById(String orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
    }

    /** Owner or ADMIN. */
    public OrderResponse getById(String orderId, AuthenticatedUser currentUser) {
        Order order = getEntityById(orderId);
        requireOwnerOrAdmin(order, currentUser);
        return OrderResponse.from(order);
    }

    /** Owner or ADMIN. */
    public List<OrderResponse> getByUserId(String userId, AuthenticatedUser currentUser) {
        if (!currentUser.canAccess(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot view another user's orders");
        }
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(OrderResponse::from)
                .toList();
    }

    public List<OrderResponse> getAll() {
        return orderRepository.findAll().stream()
                .map(OrderResponse::from)
                .toList();
    }

    /**
     * Owner or ADMIN. Refused when the payment cannot go forward (e.g. a FAILED online charge),
     * otherwise the order could ship and then never be delivered.
     */
    public OrderResponse markAsPaid(String orderId, AuthenticatedUser currentUser) {
        Order order = getEntityById(orderId);
        requireOwnerOrAdmin(order, currentUser);
        paymentService.assertOrderCanBePaid(order.getId());
        stateResolver.resolve(order.getStatus()).pay(order);
        return saveAndAnnounce(order);
    }

    public OrderResponse shipOrder(String orderId) {
        Order order = getEntityById(orderId);
        stateResolver.resolve(order.getStatus()).ship(order);
        return saveAndAnnounce(order);
    }

    public OrderResponse deliverOrder(String orderId) {
        Order order = getEntityById(orderId);
        stateResolver.resolve(order.getStatus()).deliver(order);
        // COD cash is collected at the door. Settle the payment first: if it fails, the order is not saved.
        if (order.getPaymentTransactionRef() != null) {
            paymentService.markCollected(order.getId());
        }
        return saveAndAnnounce(order);
    }

    /** Owner or ADMIN: cancelling also refunds the payment. */
    public OrderResponse cancelOrder(String orderId, String reason, AuthenticatedUser currentUser) {
        Order order = getEntityById(orderId);
        requireOwnerOrAdmin(order, currentUser);
        String effectiveReason = (reason == null || reason.isBlank()) ? "Cancelled by user" : reason.trim();
        if (effectiveReason.length() > MAX_CANCELLATION_REASON_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "Cancellation reason must be at most " + MAX_CANCELLATION_REASON_LENGTH + " characters");
        }

        stateResolver.resolve(order.getStatus()).cancel(order, effectiveReason);
        // Refund before saving: if the gateway rejects the refund, the order keeps its old status.
        if (order.getPaymentTransactionRef() != null) {
            paymentService.refundByOrderId(order.getId());
        }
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

    /** Saves, then tells listeners (notification) the order moved forward. Published only after a successful save. */
    private OrderResponse saveAndAnnounce(Order order) {
        Order saved = orderRepository.save(order);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                saved.getId(), saved.getUserId(), saved.getStatus().name(),
                saved.getPaymentMethod() != null ? saved.getPaymentMethod().name() : null, Instant.now()));
        return OrderResponse.from(saved);
    }

    private static void requireOwnerOrAdmin(Order order, AuthenticatedUser currentUser) {
        if (!currentUser.canAccess(order.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot access this order");
        }
    }
}
