package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.order.dto.OrderResponse;
import com.example.ecommerce.order.model.OrderStatus;
import com.example.ecommerce.order.service.OrderService;
import com.example.ecommerce.payment.model.PaymentMethod;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Common base of every order-based report. It fills in the fetch step once
 * and reads orders through OrderService, because the order module owns that data.
 */
public abstract class OrderReportGenerator extends AbstractReportGenerator<OrderResponse> {

    /** Prepaid orders (VNPay, MoMo) are earned once paid. */
    private static final Set<OrderStatus> PREPAID_SALE_STATUSES =
            EnumSet.of(OrderStatus.PAID, OrderStatus.SHIPPING, OrderStatus.DELIVERED);

    private final OrderService orderService;

    protected OrderReportGenerator(OrderService orderService) {
        this.orderService = orderService;
    }

    @Override
    protected final List<OrderResponse> fetchRawData() {
        return orderService.getAll();
    }

    /**
     * Orders whose money is actually earned. Same rule for every report, so revenue and top products agree.
     * COD counts only once DELIVERED: that is when the cash is collected (PaymentService.markCollected).
     * A COD order marked PAID or SHIPPING has not brought in any money yet.
     */
    protected static boolean isSale(OrderResponse order) {
        if (order.paymentMethod() == PaymentMethod.COD) {
            return order.status() == OrderStatus.DELIVERED;
        }
        return PREPAID_SALE_STATUSES.contains(order.status());
    }
}
