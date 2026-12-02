package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.analytics.dto.TopProductResponse;
import com.example.ecommerce.order.model.Order;
import com.example.ecommerce.order.model.OrderItem;
import com.example.ecommerce.order.model.OrderStatus;
import com.example.ecommerce.order.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class TopProductReportGenerator extends AbstractReportGenerator<Order> {

    private final OrderRepository orderRepository;

    @Override
    protected String reportName() {
        return "TOP_PRODUCTS_REPORT";
    }

    @Override
    protected List<Order> fetchRawData() {
        return orderRepository.findAll();
    }

    /** Hook override: cancelled orders are not sales. */
    @Override
    protected List<Order> filter(List<Order> orders) {
        return orders.stream().filter(o -> o.getStatus() != OrderStatus.CANCELLED).toList();
    }

    /** "products" = every product sold, best seller first. */
    @Override
    protected Map<String, Object> aggregateMetrics(List<Order> orders) {
        Map<String, TopProductResponse> byProduct = new HashMap<>();
        for (Order order : orders) {
            for (OrderItem item : order.getItems()) {
                BigDecimal revenue = item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
                byProduct.merge(item.getProductId(),
                        new TopProductResponse(item.getProductId(), item.getProductName(), item.getQuantity(), revenue),
                        TopProductResponse::plus);
            }
        }
        List<TopProductResponse> ranking = byProduct.values().stream()
                .sorted(Comparator.comparingLong(TopProductResponse::totalUnitsSold).reversed())
                .toList();
        return Map.of("products", ranking);
    }
}
