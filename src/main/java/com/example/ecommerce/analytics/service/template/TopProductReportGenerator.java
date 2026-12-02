package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.analytics.dto.ReportCriteria;
import com.example.ecommerce.analytics.dto.TopProductResponse;
import com.example.ecommerce.analytics.service.AnalyticsOrderReader;
import com.example.ecommerce.order.model.Order;
import com.example.ecommerce.order.model.OrderItem;
import com.example.ecommerce.order.model.OrderStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Best-selling products. Previously hand-written in AnalyticsService; now follows the same
 * Template Method skeleton as the other reports and uses the {@link #filter} hook.
 */
@Component
public class TopProductReportGenerator extends AbstractOrderReportGenerator {

    public TopProductReportGenerator(AnalyticsOrderReader orderReader) {
        super(orderReader);
    }

    @Override
    public String reportKey() {
        return "top-products";
    }

    @Override
    public String reportName() {
        return "TOP_PRODUCTS_REPORT";
    }

    /** Hook override: cancelled orders never count as sales. */
    @Override
    protected List<Order> filter(List<Order> rawData, ReportCriteria criteria) {
        return rawData.stream().filter(o -> o.getStatus() != OrderStatus.CANCELLED).toList();
    }

    @Override
    protected Map<String, Object> aggregateMetrics(List<Order> orders, ReportCriteria criteria) {
        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("products", rank(orders, criteria.limit()));
        return metrics;
    }

    /** Typed access used by the legacy GET /api/analytics/top-products endpoint. */
    public List<TopProductResponse> topProducts(ReportCriteria criteria) {
        return rank(filter(fetchRawData(criteria), criteria), criteria.limit());
    }

    private List<TopProductResponse> rank(List<Order> orders, int limit) {
        Map<String, Accumulator> byProduct = new HashMap<>();
        for (Order order : orders) {
            if (order.getItems() == null) {
                continue;
            }
            for (OrderItem item : order.getItems()) {
                Accumulator acc = byProduct.computeIfAbsent(item.getProductId(),
                        id -> new Accumulator(id, item.getProductName()));
                acc.units += item.getQuantity();
                BigDecimal unitPrice = item.getUnitPrice() == null ? BigDecimal.ZERO : item.getUnitPrice();
                acc.revenue = acc.revenue.add(unitPrice.multiply(BigDecimal.valueOf(item.getQuantity())));
            }
        }
        return byProduct.values().stream()
                .sorted(Comparator.comparingLong((Accumulator a) -> a.units).reversed())
                .limit(limit)
                .map(a -> new TopProductResponse(a.productId, a.productName, a.units, a.revenue))
                .toList();
    }

    private static final class Accumulator {
        private final String productId;
        private final String productName;
        private long units;
        private BigDecimal revenue = BigDecimal.ZERO;

        private Accumulator(String productId, String productName) {
            this.productId = productId;
            this.productName = productName;
        }
    }
}
