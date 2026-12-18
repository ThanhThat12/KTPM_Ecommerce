package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.analytics.dto.TopProductResponse;
import com.example.ecommerce.order.dto.OrderResponse;
import com.example.ecommerce.order.model.OrderItem;
import com.example.ecommerce.order.service.OrderService;
import com.example.ecommerce.payment.service.PaymentService;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class TopProductReportGenerator extends OrderReportGenerator {

    private static final String PRODUCTS = "products";

    public TopProductReportGenerator(OrderService orderService, PaymentService paymentService) {
        super(orderService, paymentService);
    }

    @Override
    protected String reportName() {
        return "TOP_PRODUCTS_REPORT";
    }

    /** Hook override: only real sales count (same rule as the revenue report). */
    @Override
    protected List<OrderResponse> filter(List<OrderResponse> orders) {
        return sales(orders);
    }

    /** Most units first; ties go to the higher revenue, then productId, so the order never depends on the HashMap. */
    private static final Comparator<TopProductResponse> BEST_SELLER_FIRST =
            Comparator.comparingLong(TopProductResponse::totalUnitsSold).reversed()
                    .thenComparing(TopProductResponse::totalRevenue, Comparator.reverseOrder())
                    .thenComparing(TopProductResponse::productId);

    /** "products" = every product sold, best seller first. */
    @Override
    protected Map<String, Object> aggregateMetrics(List<OrderResponse> orders) {
        Map<String, TopProductResponse> byProduct = new HashMap<>();
        for (OrderResponse order : orders) {
            for (OrderItem item : order.items()) {
                BigDecimal revenue = item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
                byProduct.merge(item.getProductId(),
                        new TopProductResponse(item.getProductId(), item.getProductName(), item.getQuantity(), revenue),
                        TopProductResponse::plus);
            }
        }
        List<TopProductResponse> ranking = byProduct.values().stream()
                .sorted(BEST_SELLER_FIRST)
                .toList();
        return Map.of(PRODUCTS, ranking);
    }

    /** Runs the template and returns the ranking typed, so callers never touch the metrics map. */
    @SuppressWarnings("unchecked")
    public List<TopProductResponse> ranking() {
        return (List<TopProductResponse>) generate().metrics().get(PRODUCTS);
    }
}
