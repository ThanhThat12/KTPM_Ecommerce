package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.analytics.dto.ReportCriteria;
import com.example.ecommerce.analytics.service.AnalyticsOrderReader;
import com.example.ecommerce.order.model.Order;
import com.example.ecommerce.order.model.OrderStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class OrderStatusReportGenerator extends AbstractOrderReportGenerator {

    public OrderStatusReportGenerator(AnalyticsOrderReader orderReader) {
        super(orderReader);
    }

    @Override
    public String reportKey() {
        return "orders-by-status";
    }

    @Override
    public String reportName() {
        return "ORDER_STATUS_BREAKDOWN_REPORT";
    }

    @Override
    protected Map<String, Object> aggregateMetrics(List<Order> orders, ReportCriteria criteria) {
        // Single pass over the orders instead of one stream per status.
        Map<OrderStatus, Long> byStatus = new EnumMap<>(OrderStatus.class);
        for (OrderStatus status : OrderStatus.values()) {
            byStatus.put(status, 0L);
        }
        for (Order order : orders) {
            if (order.getStatus() != null) {
                byStatus.merge(order.getStatus(), 1L, Long::sum);
            }
        }

        Map<String, Object> counts = new LinkedHashMap<>();
        byStatus.forEach((status, count) -> counts.put(status.name(), count));
        counts.put("TOTAL", orders.size());
        return counts;
    }
}
