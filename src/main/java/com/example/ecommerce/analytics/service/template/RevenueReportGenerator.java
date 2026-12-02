package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.order.model.Order;
import com.example.ecommerce.order.model.OrderStatus;
import com.example.ecommerce.order.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class RevenueReportGenerator extends AbstractReportGenerator<Order> {

    /** Money is earned only once the order is paid (COD still PENDING is not revenue yet). */
    private static final Set<OrderStatus> EARNED = Set.of(OrderStatus.PAID, OrderStatus.SHIPPING, OrderStatus.DELIVERED);

    private final OrderRepository orderRepository;

    @Override
    protected String reportName() {
        return "REVENUE_SUMMARY_REPORT";
    }

    @Override
    protected List<Order> fetchRawData() {
        return orderRepository.findAll();
    }

    @Override
    protected Map<String, Object> aggregateMetrics(List<Order> orders) {
        List<Order> earned = orders.stream().filter(o -> EARNED.contains(o.getStatus())).toList();
        BigDecimal revenue = earned.stream().map(Order::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal average = earned.isEmpty()
                ? BigDecimal.ZERO
                : revenue.divide(BigDecimal.valueOf(earned.size()), 2, RoundingMode.HALF_UP);

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("totalOrders", orders.size());
        metrics.put("completedOrActiveOrders", earned.size());
        metrics.put("totalRevenue", revenue);
        metrics.put("averageOrderValue", average);
        return metrics;
    }
}
