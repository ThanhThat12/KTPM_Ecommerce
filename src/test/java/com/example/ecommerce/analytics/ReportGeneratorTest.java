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
import com.example.ecommerce.payment.model.PaymentMethod;
import com.example.ecommerce.payment.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReportGeneratorTest {

    private OrderService orderService;
    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        orderService = mock(OrderService.class);
        paymentService = mock(PaymentService.class);
        when(orderService.getAll()).thenReturn(List.of(
                order("o1", OrderStatus.PAID, "100", item("p1", "Ao", "50", 2)),
                order("o2", OrderStatus.DELIVERED, "300", item("p2", "Quan", "300", 1)),
                order("o3", OrderStatus.PENDING, "70", item("p1", "Ao", "35", 2)),
                order("o4", OrderStatus.CANCELLED, "999", item("p3", "Giay", "999", 5))
        ));
        // o3: charge failed, o4: refunded, so only o1 and o2 have a COMPLETED payment.
        when(paymentService.completedOrderIds()).thenReturn(Set.of("o1", "o2"));
    }

    @Test
    void codCountsAsRevenueOnlyOnceDelivered() {
        when(orderService.getAll()).thenReturn(List.of(
                order("c1", OrderStatus.PAID, PaymentMethod.COD, "100", item("p1", "Ao", "100", 1)),
                order("c2", OrderStatus.SHIPPING, PaymentMethod.COD, "200", item("p1", "Ao", "200", 1)),
                order("c3", OrderStatus.DELIVERED, PaymentMethod.COD, "300", item("p2", "Quan", "300", 1)),
                order("m1", OrderStatus.PAID, PaymentMethod.MOMO, "400", item("p3", "Giay", "400", 1))
        ));
        when(paymentService.completedOrderIds()).thenReturn(Set.of("c3", "m1"));

        ReportResponse report = revenue().generate();
        assertEquals(new BigDecimal("700"), report.metrics().get("totalRevenue")); // 300 COD delivered + 400 MoMo paid
        assertEquals(2, report.metrics().get("completedOrActiveOrders"));

        List<TopProductResponse> top = topProducts().getTopProducts(10);
        assertEquals(List.of("p2", "p3"), top.stream().map(TopProductResponse::productId).sorted().toList());
    }

    @Test
    void paymentMustBeCompletedWhateverTheOrderStatusSays() {
        // Data from before payment settlement: the order status moved on, the money never came in.
        when(orderService.getAll()).thenReturn(List.of(
                order("failed", OrderStatus.PAID, PaymentMethod.VNPAY, "100", item("p1", "Ao", "100", 1)),
                order("uncollected", OrderStatus.DELIVERED, PaymentMethod.COD, "200", item("p1", "Ao", "200", 1)),
                order("noPayment", OrderStatus.DELIVERED, PaymentMethod.MOMO, "300", item("p1", "Ao", "300", 1)),
                order("refunded", OrderStatus.CANCELLED, PaymentMethod.MOMO, "400", item("p1", "Ao", "400", 1)),
                order("ok", OrderStatus.SHIPPING, PaymentMethod.VNPAY, "500", item("p2", "Quan", "500", 1))
        ));
        when(paymentService.completedOrderIds()).thenReturn(Set.of("ok"));

        ReportResponse report = revenue().generate();
        assertEquals(5, report.metrics().get("totalOrders"));
        assertEquals(1, report.metrics().get("completedOrActiveOrders"));
        assertEquals(new BigDecimal("500"), report.metrics().get("totalRevenue"));

        assertEquals(List.of("p2"), topProducts().getTopProducts(10).stream().map(TopProductResponse::productId).toList());
    }

    @Test
    void completedPaymentAloneIsNotEnoughWhenTheOrderStatusDisagrees() {
        when(orderService.getAll()).thenReturn(List.of(
                order("codShipping", OrderStatus.SHIPPING, PaymentMethod.COD, "100", item("p1", "Ao", "100", 1)),
                order("pending", OrderStatus.PENDING, PaymentMethod.VNPAY, "200", item("p1", "Ao", "200", 1)),
                order("cancelled", OrderStatus.CANCELLED, PaymentMethod.VNPAY, "300", item("p1", "Ao", "300", 1))
        ));
        when(paymentService.completedOrderIds()).thenReturn(Set.of("codShipping", "pending", "cancelled"));

        assertEquals(BigDecimal.ZERO, revenue().generate().metrics().get("totalRevenue"));
    }

    @Test
    void revenueCountsOnlyPaidShippingDelivered() {
        ReportResponse report = revenue().generate();

        assertEquals("REVENUE_SUMMARY_REPORT", report.reportName());
        assertEquals(4, report.metrics().get("totalOrders"));
        assertEquals(2, report.metrics().get("completedOrActiveOrders"));
        assertEquals(new BigDecimal("400"), report.metrics().get("totalRevenue"));
        assertEquals(new BigDecimal("200.00"), report.metrics().get("averageOrderValue"));
    }

    @Test
    void orderStatusReportCountsEveryStatusWithoutLookingUpPayments() {
        ReportResponse report = new OrderStatusReportGenerator(orderService, paymentService).generate();

        assertEquals(1L, report.metrics().get("PAID"));
        assertEquals(1L, report.metrics().get("PENDING"));
        assertEquals(0L, report.metrics().get("SHIPPING"));
        assertEquals(4L, report.metrics().get("TOTAL"));
        verify(paymentService, never()).completedOrderIds();
    }

    @Test
    void topProductsCountOnlySalesLikeRevenueAndAreLimited() {
        AnalyticsService service = topProducts();

        List<TopProductResponse> top = service.getTopProducts(10);
        // p3 is only in a CANCELLED order; the PENDING line of p1 is not a sale yet.
        // Amounts are unit price x quantity, before vouchers and shipping.
        assertEquals(List.of(
                new TopProductResponse("p1", "Ao", 2, new BigDecimal("100")),
                new TopProductResponse("p2", "Quan", 1, new BigDecimal("300"))), top);

        assertEquals(1, service.getTopProducts(1).size());
    }

    @Test
    void topProductTiesAreBrokenByRevenueThenProductId() {
        when(orderService.getAll()).thenReturn(List.of(
                order("o1", OrderStatus.PAID, "10", item("pB", "B", "10", 1)),
                order("o2", OrderStatus.PAID, "10", item("pA", "A", "10", 1)),
                order("o3", OrderStatus.PAID, "50", item("pC", "C", "50", 1))
        ));
        when(paymentService.completedOrderIds()).thenReturn(Set.of("o1", "o2", "o3"));

        List<TopProductResponse> top = topProducts().getTopProducts(10);

        assertEquals(List.of("pC", "pA", "pB"), top.stream().map(TopProductResponse::productId).toList());
    }

    private RevenueReportGenerator revenue() {
        return new RevenueReportGenerator(orderService, paymentService);
    }

    private AnalyticsService topProducts() {
        return new AnalyticsService(null, null, new TopProductReportGenerator(orderService, paymentService));
    }

    private static OrderResponse order(String id, OrderStatus status, String total, OrderItem item) {
        return order(id, status, PaymentMethod.VNPAY, total, item);
    }

    private static OrderResponse order(String id, OrderStatus status, PaymentMethod method, String total, OrderItem item) {
        return new OrderResponse(id, "u1", List.of(item), null, new BigDecimal(total),
                null, null, method, null, null, status, null, null);
    }

    private static OrderItem item(String productId, String name, String unitPrice, int qty) {
        return OrderItem.builder().productId(productId).productName(name)
                .unitPrice(new BigDecimal(unitPrice)).quantity(qty).build();
    }
}
