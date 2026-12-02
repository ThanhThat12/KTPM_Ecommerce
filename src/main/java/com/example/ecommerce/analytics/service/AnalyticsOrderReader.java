package com.example.ecommerce.analytics.service;

import com.example.ecommerce.analytics.dto.ReportCriteria;
import com.example.ecommerce.order.model.Order;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Read-only access to orders for reporting.
 * <p>
 * Replaces direct use of the order module's OrderRepository (which belongs to another module and
 * is meant for writes) and pushes the date filter down to MongoDB, so only orders inside
 * the requested period are loaded instead of {@code findAll()} on every report.
 */
@Component
@RequiredArgsConstructor
public class AnalyticsOrderReader {

    private final MongoTemplate mongoTemplate;

    public List<Order> findOrders(ReportCriteria criteria) {
        Query query = new Query();
        if (criteria.from() != null || criteria.to() != null) {
            Criteria createdAt = Criteria.where("createdAt");
            if (criteria.from() != null) {
                createdAt = createdAt.gte(criteria.from());
            }
            if (criteria.to() != null) {
                createdAt = createdAt.lt(criteria.to());
            }
            query.addCriteria(createdAt);
        }
        return mongoTemplate.find(query, Order.class);
    }
}
