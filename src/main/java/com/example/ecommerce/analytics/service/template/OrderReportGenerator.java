package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.order.dto.OrderResponse;
import com.example.ecommerce.order.model.OrderStatus;
import com.example.ecommerce.order.service.OrderService;
import com.example.ecommerce.payment.model.PaymentMethod;
import com.example.ecommerce.payment.service.PaymentService;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Common base of every order-based report. It fills in the fetch step once
 * and reads orders through OrderService, because the order module owns that data.
 */
public abstract class OrderReportGenerator extends AbstractReportGenerator<OrderResponse> {

    /** Prepaid orders (VNPay, MoMo) are earned once paid. */
    private static final Set<OrderStatus> PREPAID_SALE_STATUSES =
            EnumSet.of(OrderStatus.PAID, OrderStatus.SHIPPING, OrderStatus.DELIVERED);

    private final OrderService orderService;
    private final PaymentService paymentService;

    protected OrderReportGenerator(OrderService orderService, PaymentService paymentService) {
        this.orderService = orderService;
        this.paymentService = paymentService;
    }

    @Override
    protected final List<OrderResponse> fetchRawData() {
        return orderService.getAll();
    }

    /**
     * Orders whose money has actually come in. Same rule for every report, so revenue and top products agree.
     * Payments are looked up once per report, and only by the reports that need them.
     */
    protected final List<OrderResponse> sales(List<OrderResponse> orders) {
        Set<String> paidOrderIds = paymentService.completedOrderIds();
        return orders.stream().filter(order -> isSale(order, paidOrderIds)).toList();
    }

    /**
     * A sale needs both:
     * <ul>
     *   <li>its payment is COMPLETED: rules out old data where the order status moved on but the payment
     *       FAILED or was never collected, and orders with no payment record at all (no proof of money);</li>
     *   <li>the order status agrees: COD only once DELIVERED (cash collected by PaymentService.markCollected),
     *       prepaid from PAID. PENDING and CANCELLED never count.</li>
     * </ul>
     */
    static boolean isSale(OrderResponse order, Set<String> paidOrderIds) {
        if (order.id() == null || !paidOrderIds.contains(order.id())) {
            return false;
        }
        if (order.paymentMethod() == PaymentMethod.COD) {
            return order.status() == OrderStatus.DELIVERED;
        }
        return PREPAID_SALE_STATUSES.contains(order.status());
    }
}
