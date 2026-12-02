package com.example.ecommerce.analytics;

import com.example.ecommerce.analytics.dto.ReportCriteria;
import com.example.ecommerce.analytics.dto.ReportResponse;
import com.example.ecommerce.analytics.dto.RevenuePoint;
import com.example.ecommerce.analytics.dto.TopProductResponse;
import com.example.ecommerce.analytics.service.AnalyticsOrderReader;
import com.example.ecommerce.analytics.service.ReportGeneratorRegistry;
import com.example.ecommerce.analytics.service.template.OrderStatusReportGenerator;
import com.example.ecommerce.analytics.service.template.RevenueReportGenerator;
import com.example.ecommerce.analytics.service.template.RevenueTimelineReportGenerator;
import com.example.ecommerce.analytics.service.template.TopProductReportGenerator;
import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.order.model.Order;
import com.example.ecommerce.order.model.OrderItem;
import com.example.ecommerce.order.model.OrderStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportGeneratorTest {

    private AnalyticsOrderReader reader;

    @BeforeEach
    void setUp() {
        reader = mock(AnalyticsOrderReader.class);
        when(reader.findOrders(any())).thenReturn(List.of(
                order(OrderStatus.PAID, "100", "2026-11-01T03:00:00Z", item("p1", "Ao", "50", 2)),
                order(OrderStatus.DELIVERED, "300", "2026-11-01T05:00:00Z", item("p2", "Quan", "300", 1)),
                order(OrderStatus.PENDING, "70", "2026-11-02T03:00:00Z", item("p1", "Ao", "35", 2)),
                order(OrderStatus.CANCELLED, "999", "2026-11-02T04:00:00Z", item("p3", "Giay", "999", 5))
        ));
    }

    @Test
    void revenueCountsOnlyPaidShippingDelivered() {
        ReportResponse report = new RevenueReportGenerator(reader).generate(ReportCriteria.allTime());

        assertEquals("revenue", report.reportKey());
        assertEquals(4, report.metrics().get("totalOrders"));
        assertEquals(2, report.metrics().get("completedOrActiveOrders"));
        assertEquals(new BigDecimal("400"), report.metrics().get("totalRevenue"));
        assertEquals(new BigDecimal("200.00"), report.metrics().get("averageOrderValue"));
        assertEquals(new BigDecimal("70"), report.metrics().get("pendingRevenue"));
        assertEquals(1L, report.metrics().get("cancelledOrders"));
    }

    @Test
    void orderStatusReportCountsEveryStatus() {
        ReportResponse report = new OrderStatusReportGenerator(reader).generate(ReportCriteria.allTime());

        assertEquals(1L, report.metrics().get("PAID"));
        assertEquals(1L, report.metrics().get("PENDING"));
        assertEquals(0L, report.metrics().get("SHIPPING"));
        assertEquals(4, report.metrics().get("TOTAL"));
    }

    @Test
    void topProductsIgnoreCancelledOrdersViaHook() {
        List<TopProductResponse> top = new TopProductReportGenerator(reader).topProducts(ReportCriteria.allTime());

        assertEquals(2, top.size()); // p3 only appears in a cancelled order
        assertEquals("p1", top.get(0).productId());
        assertEquals(4, top.get(0).totalUnitsSold());
    }

    @Test
    void timelineGroupsRevenueByDay() {
        ReportResponse report = new RevenueTimelineReportGenerator(reader).generate(ReportCriteria.allTime());

        @SuppressWarnings("unchecked")
        List<RevenuePoint> points = (List<RevenuePoint>) report.metrics().get("points");
        assertEquals(1, points.size()); // only 2026-11-01 has revenue orders
        assertEquals(new RevenuePoint("2026-11-01", 2, new BigDecimal("400")), points.get(0));
    }

    @Test
    void registryFindsReportsByKeyAndRejectsUnknown() {
        ReportGeneratorRegistry registry = new ReportGeneratorRegistry(List.of(
                new RevenueReportGenerator(reader), new OrderStatusReportGenerator(reader)));

        assertEquals("orders-by-status", registry.get("orders-by-status").reportKey());
        BusinessException ex = assertThrows(BusinessException.class, () -> registry.get("nope"));
        assertEquals(ErrorCode.REPORT_NOT_FOUND, ex.getErrorCode());
    }

    @Test
    void criteriaConvertsInclusiveDatesAndValidatesRange() {
        ReportCriteria c = ReportCriteria.of(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), 500);

        assertEquals(Instant.parse("2026-10-31T17:00:00Z"), c.from()); // 00:00 in Vietnam (UTC+7)
        assertEquals(Instant.parse("2026-11-30T17:00:00Z"), c.to());   // exclusive: start of Dec 1st
        assertEquals(ReportCriteria.MAX_LIMIT, c.limit());
        assertThrows(BusinessException.class, () ->
                ReportCriteria.of(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 11, 1), null));
    }

    private static Order order(OrderStatus status, String total, String createdAt, OrderItem item) {
        Order order = Order.builder()
                .status(status)
                .totalAmount(new BigDecimal(total))
                .items(List.of(item))
                .build();
        order.setCreatedAt(Instant.parse(createdAt));
        return order;
    }

    private static OrderItem item(String productId, String name, String unitPrice, int qty) {
        return OrderItem.builder().productId(productId).productName(name)
                .unitPrice(new BigDecimal(unitPrice)).quantity(qty).build();
    }
}
