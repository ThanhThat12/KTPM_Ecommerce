package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.analytics.dto.ReportCriteria;
import com.example.ecommerce.analytics.service.AnalyticsOrderReader;
import com.example.ecommerce.order.model.Order;
import com.example.ecommerce.order.model.OrderStatus;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Shared base for every report built from orders: implements step 1 (fetchRawData) once,
 * so concrete reports only implement aggregation.
 */
public abstract class AbstractOrderReportGenerator extends AbstractReportGenerator<Order> {

    /**
     * Orders whose money is considered earned. PENDING is excluded (e.g. COD not collected yet)
     * and CANCELLED is excluded (refunded / voided).
     */
    protected static final Set<OrderStatus> REVENUE_STATUSES =
            EnumSet.of(OrderStatus.PAID, OrderStatus.SHIPPING, OrderStatus.DELIVERED);

    private final AnalyticsOrderReader orderReader;

    protected AbstractOrderReportGenerator(AnalyticsOrderReader orderReader) {
        this.orderReader = orderReader;
    }

    @Override
    protected List<Order> fetchRawData(ReportCriteria criteria) {
        return orderReader.findOrders(criteria);
    }

    protected static boolean isRevenue(Order order) {
        return REVENUE_STATUSES.contains(order.getStatus());
    }

    protected static BigDecimal amountOf(Order order) {
        return order.getTotalAmount() == null ? BigDecimal.ZERO : order.getTotalAmount();
    }
}
