package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.order.dto.OrderResponse;
import com.example.ecommerce.order.model.OrderStatus;
import com.example.ecommerce.order.service.OrderService;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Common base of every order-based report. It fills in the fetch step once
 * and reads orders through OrderService, because the order module owns that data.
 */
public abstract class OrderReportGenerator extends AbstractReportGenerator<OrderResponse> {

    /** Orders whose money is actually earned. A COD order still PENDING is not a sale yet. */
    private static final Set<OrderStatus> SALE_STATUSES =
            EnumSet.of(OrderStatus.PAID, OrderStatus.SHIPPING, OrderStatus.DELIVERED);

    private final OrderService orderService;

    protected OrderReportGenerator(OrderService orderService) {
        this.orderService = orderService;
    }

    @Override
    protected final List<OrderResponse> fetchRawData() {
        return orderService.getAll();
    }

    /** Same rule for every report, so revenue and top products always agree. */
    protected static boolean isSale(OrderResponse order) {
        return SALE_STATUSES.contains(order.status());
    }
}
