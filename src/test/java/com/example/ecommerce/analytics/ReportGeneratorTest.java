package com.example.ecommerce.analytics;

import com.example.ecommerce.analytics.dto.ReportResponse;
import com.example.ecommerce.analytics.dto.TopProductResponse;
import com.example.ecommerce.analytics.service.AnalyticsService;
import com.example.ecommerce.analytics.service.template.OrderStatusReportGenerator;
import com.example.ecommerce.analytics.service.template.RevenueReportGenerator;
import com.example.ecommerce.analytics.service.template.TopProductReportGenerator;
import com.example.ecommerce.order.model.Order;
import com.example.ecommerce.order.model.OrderItem;
import com.example.ecommerce.order.model.OrderStatus;
import com.example.ecommerce.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportGeneratorTest {

    private OrderRepository orderRepository;

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        when(orderRepository.findAll()).thenReturn(List.of(
                order(OrderStatus.PAID, "100", item("p1", "Ao", "50", 2)),
                order(OrderStatus.DELIVERED, "300", item("p2", "Quan", "300", 1)),
                order(OrderStatus.PENDING, "70", item("p1", "Ao", "35", 2)),
                order(OrderStatus.CANCELLED, "999", item("p3", "Giay", "999", 5))
        ));
    }

    @Test
    void revenueCountsOnlyPaidShippingDelivered() {
        ReportResponse report = new RevenueReportGenerator(orderRepository).generate();

        assertEquals("REVENUE_SUMMARY_REPORT", report.reportName());
        assertEquals(4, report.metrics().get("totalOrders"));
        assertEquals(2, report.metrics().get("completedOrActiveOrders"));
        assertEquals(new BigDecimal("400"), report.metrics().get("totalRevenue"));
        assertEquals(new BigDecimal("200.00"), report.metrics().get("averageOrderValue"));
    }

    @Test
    void orderStatusReportCountsEveryStatus() {
        ReportResponse report = new OrderStatusReportGenerator(orderRepository).generate();

        assertEquals(1L, report.metrics().get("PAID"));
        assertEquals(1L, report.metrics().get("PENDING"));
        assertEquals(0L, report.metrics().get("SHIPPING"));
        assertEquals(4, report.metrics().get("TOTAL"));
    }

    @Test
    void topProductsIgnoreCancelledOrdersViaHookAndAreLimited() {
        AnalyticsService service = new AnalyticsService(null, null, new TopProductReportGenerator(orderRepository));

        List<TopProductResponse> top = service.getTopProducts(10);
        assertEquals(2, top.size()); // p3 only appears in a cancelled order
        assertEquals(new TopProductResponse("p1", "Ao", 4, new BigDecimal("170")), top.get(0));

        assertEquals(1, service.getTopProducts(1).size());
    }

    private static Order order(OrderStatus status, String total, OrderItem item) {
        return Order.builder().status(status).totalAmount(new BigDecimal(total)).items(List.of(item)).build();
    }

    private static OrderItem item(String productId, String name, String unitPrice, int qty) {
        return OrderItem.builder().productId(productId).productName(name)
                .unitPrice(new BigDecimal(unitPrice)).quantity(qty).build();
    }
}
