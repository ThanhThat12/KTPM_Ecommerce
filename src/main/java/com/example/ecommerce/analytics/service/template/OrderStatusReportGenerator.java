package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.order.dto.OrderResponse;
import com.example.ecommerce.order.model.OrderStatus;
import com.example.ecommerce.order.service.OrderService;
import com.example.ecommerce.payment.service.PaymentService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class OrderStatusReportGenerator extends OrderReportGenerator {

    public OrderStatusReportGenerator(OrderService orderService, PaymentService paymentService) {
        super(orderService, paymentService);
    }

    @Override
    protected String reportName() {
        return "ORDER_STATUS_BREAKDOWN_REPORT";
    }

    /** One entry per status (0 when none), in lifecycle order, then TOTAL. */
    @Override
    protected Map<String, Object> aggregateMetrics(List<OrderResponse> orders) {
        Map<String, Object> counts = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            counts.put(status.name(), orders.stream().filter(o -> o.status() == status).count());
        }
        counts.put("TOTAL", (long) orders.size());
        return counts;
    }
}
