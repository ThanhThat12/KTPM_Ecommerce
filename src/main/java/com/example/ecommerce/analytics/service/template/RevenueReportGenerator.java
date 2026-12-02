package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.analytics.dto.ReportCriteria;
import com.example.ecommerce.analytics.service.AnalyticsOrderReader;
import com.example.ecommerce.order.model.Order;
import com.example.ecommerce.order.model.OrderStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class RevenueReportGenerator extends AbstractOrderReportGenerator {

    public RevenueReportGenerator(AnalyticsOrderReader orderReader) {
        super(orderReader);
    }

    @Override
    public String reportKey() {
        return "revenue";
    }

    @Override
    public String reportName() {
        return "REVENUE_SUMMARY_REPORT";
    }

    @Override
    protected Map<String, Object> aggregateMetrics(List<Order> orders, ReportCriteria criteria) {
        List<Order> revenueOrders = orders.stream().filter(AbstractOrderReportGenerator::isRevenue).toList();
        List<Order> pendingOrders = orders.stream().filter(o -> o.getStatus() == OrderStatus.PENDING).toList();
        long cancelledOrders = orders.stream().filter(o -> o.getStatus() == OrderStatus.CANCELLED).count();

        BigDecimal totalRevenue = sum(revenueOrders);
        BigDecimal pendingRevenue = sum(pendingOrders);
        BigDecimal avgOrderValue = revenueOrders.isEmpty()
                ? BigDecimal.ZERO
                : totalRevenue.divide(BigDecimal.valueOf(revenueOrders.size()), 2, RoundingMode.HALF_UP);

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("totalOrders", orders.size());
        // Key name kept for frontend compatibility: number of orders counted as revenue (PAID/SHIPPING/DELIVERED).
        metrics.put("completedOrActiveOrders", revenueOrders.size());
        metrics.put("totalRevenue", totalRevenue);
        metrics.put("averageOrderValue", avgOrderValue);
        metrics.put("pendingOrders", pendingOrders.size());
        metrics.put("pendingRevenue", pendingRevenue);
        metrics.put("cancelledOrders", cancelledOrders);
        return metrics;
    }

    private static BigDecimal sum(List<Order> orders) {
        return orders.stream().map(AbstractOrderReportGenerator::amountOf).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
