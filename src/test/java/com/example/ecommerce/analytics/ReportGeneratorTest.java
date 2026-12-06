package com.example.ecommerce.analytics;

import com.example.ecommerce.analytics.dto.ReportResponse;
import com.example.ecommerce.analytics.dto.TopProductResponse;
import com.example.ecommerce.analytics.service.AnalyticsService;
import com.example.ecommerce.analytics.service.template.OrderStatusReportGenerator;
import com.example.ecommerce.analytics.service.template.RevenueReportGenerator;
import com.example.ecommerce.analytics.service.template.TopProductReportGenerator;
import com.example.ecommerce.order.dto.OrderResponse;
import com.example.ecommerce.order.model.OrderItem;
import com.example.ecommerce.order.model.OrderStatus;
import com.example.ecommerce.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportGeneratorTest {

    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderService = mock(OrderService.class);
        when(orderService.getAll()).thenReturn(List.of(
                order(OrderStatus.PAID, "100", item("p1", "Ao", "50", 2)),
                order(OrderStatus.DELIVERED, "300", item("p2", "Quan", "300", 1)),
                order(OrderStatus.PENDING, "70", item("p1", "Ao", "35", 2)),
                order(OrderStatus.CANCELLED, "999", item("p3", "Giay", "999", 5))
        ));
    }

    @Test
    void revenueCountsOnlyPaidShippingDelivered() {
        ReportResponse report = new RevenueReportGenerator(orderService).generate();

        assertEquals("REVENUE_SUMMARY_REPORT", report.reportName());
        assertEquals(4, report.metrics().get("totalOrders"));
        assertEquals(2, report.metrics().get("completedOrActiveOrders"));
        assertEquals(new BigDecimal("400"), report.metrics().get("totalRevenue"));
        assertEquals(new BigDecimal("200.00"), report.metrics().get("averageOrderValue"));
    }

    @Test
    void orderStatusReportCountsEveryStatus() {
        ReportResponse report = new OrderStatusReportGenerator(orderService).generate();

        assertEquals(1L, report.metrics().get("PAID"));
        assertEquals(1L, report.metrics().get("PENDING"));
        assertEquals(0L, report.metrics().get("SHIPPING"));
        assertEquals(4L, report.metrics().get("TOTAL"));
    }

    @Test
    void topProductsCountOnlySalesLikeRevenueAndAreLimited() {
        AnalyticsService service = new AnalyticsService(null, null, new TopProductReportGenerator(orderService));

        List<TopProductResponse> top = service.getTopProducts(10);
        // p3 is only in a CANCELLED order; the PENDING line of p1 is not a sale yet.
        assertEquals(List.of(
                new TopProductResponse("p1", "Ao", 2, new BigDecimal("100")),
                new TopProductResponse("p2", "Quan", 1, new BigDecimal("300"))), top);

        assertEquals(1, service.getTopProducts(1).size());
    }

    private static OrderResponse order(OrderStatus status, String total, OrderItem item) {
        return new OrderResponse(null, "u1", List.of(item), null, new BigDecimal(total),
                null, null, null, null, null, status, null, null);
    }

    private static OrderItem item(String productId, String name, String unitPrice, int qty) {
        return OrderItem.builder().productId(productId).productName(name)
                .unitPrice(new BigDecimal(unitPrice)).quantity(qty).build();
    }
}
