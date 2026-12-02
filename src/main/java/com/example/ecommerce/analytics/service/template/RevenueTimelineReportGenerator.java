package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.analytics.dto.ReportCriteria;
import com.example.ecommerce.analytics.dto.RevenuePoint;
import com.example.ecommerce.analytics.service.AnalyticsOrderReader;
import com.example.ecommerce.order.model.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Daily revenue for charts. A brand-new report added WITHOUT editing AnalyticsService or
 * AnalyticsController: ReportGeneratorRegistry picks it up automatically.
 */
@Component
public class RevenueTimelineReportGenerator extends AbstractOrderReportGenerator {

    public RevenueTimelineReportGenerator(AnalyticsOrderReader orderReader) {
        super(orderReader);
    }

    @Override
    public String reportKey() {
        return "revenue-timeline";
    }

    @Override
    public String reportName() {
        return "DAILY_REVENUE_TIMELINE_REPORT";
    }

    /** Hook override: only orders that count as revenue and have a creation date. */
    @Override
    protected List<Order> filter(List<Order> rawData, ReportCriteria criteria) {
        return rawData.stream()
                .filter(AbstractOrderReportGenerator::isRevenue)
                .filter(o -> o.getCreatedAt() != null)
                .toList();
    }

    @Override
    protected Map<String, Object> aggregateMetrics(List<Order> orders, ReportCriteria criteria) {
        // TreeMap keeps the days sorted chronologically.
        Map<LocalDate, long[]> counts = new TreeMap<>();
        Map<LocalDate, BigDecimal> revenue = new TreeMap<>();
        for (Order order : orders) {
            LocalDate day = order.getCreatedAt().atZone(ReportCriteria.ZONE).toLocalDate();
            counts.computeIfAbsent(day, d -> new long[1])[0]++;
            revenue.merge(day, amountOf(order), BigDecimal::add);
        }

        List<RevenuePoint> points = counts.keySet().stream()
                .map(day -> new RevenuePoint(day.toString(), counts.get(day)[0], revenue.get(day)))
                .toList();

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("points", points);
        return metrics;
    }
}
