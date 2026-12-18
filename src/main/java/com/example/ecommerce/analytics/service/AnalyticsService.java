package com.example.ecommerce.analytics.service;

import com.example.ecommerce.analytics.dto.ReportResponse;
import com.example.ecommerce.analytics.dto.TopProductResponse;
import com.example.ecommerce.analytics.service.template.OrderStatusReportGenerator;
import com.example.ecommerce.analytics.service.template.RevenueReportGenerator;
import com.example.ecommerce.analytics.service.template.TopProductReportGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private final RevenueReportGenerator revenueReportGenerator;
    private final OrderStatusReportGenerator orderStatusReportGenerator;
    private final TopProductReportGenerator topProductReportGenerator;

    public ReportResponse getRevenueReport() {
        return revenueReportGenerator.generate();
    }

    public ReportResponse getOrderStatusReport() {
        return orderStatusReportGenerator.generate();
    }

    /** limit is clamped to 1..50. */
    public List<TopProductResponse> getTopProducts(int limit) {
        return topProductReportGenerator.ranking().stream().limit(Math.clamp(limit, 1, 50)).toList();
    }
}
