package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.order.dto.OrderResponse;
import com.example.ecommerce.order.service.OrderService;
import com.example.ecommerce.payment.service.PaymentService;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class RevenueReportGenerator extends OrderReportGenerator {

    public RevenueReportGenerator(OrderService orderService, PaymentService paymentService) {
        super(orderService, paymentService);
    }

    @Override
    protected String reportName() {
        return "REVENUE_SUMMARY_REPORT";
    }

    /** No filter hook here: totalOrders must still count every order. */
    @Override
    protected Map<String, Object> aggregateMetrics(List<OrderResponse> orders) {
        List<OrderResponse> sales = sales(orders);
        BigDecimal revenue = sales.stream().map(OrderResponse::totalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal average = sales.isEmpty()
                ? BigDecimal.ZERO
                : revenue.divide(BigDecimal.valueOf(sales.size()), 2, RoundingMode.HALF_UP);

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("totalOrders", orders.size());
        metrics.put("completedOrActiveOrders", sales.size());
        metrics.put("totalRevenue", revenue);
        metrics.put("averageOrderValue", average);
        return metrics;
    }
}
