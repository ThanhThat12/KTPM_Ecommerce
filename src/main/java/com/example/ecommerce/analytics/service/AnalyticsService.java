package com.example.ecommerce.analytics.service;

import com.example.ecommerce.analytics.dto.ReportCriteria;
import com.example.ecommerce.analytics.dto.ReportInfo;
import com.example.ecommerce.analytics.dto.ReportResponse;
import com.example.ecommerce.analytics.dto.TopProductResponse;
import com.example.ecommerce.analytics.service.template.TopProductReportGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private final ReportGeneratorRegistry registry;
    private final TopProductReportGenerator topProductReportGenerator;

    /** Generic entry point: any registered report by key. */
    public ReportResponse getReport(String reportKey, ReportCriteria criteria) {
        return registry.get(reportKey).generate(criteria);
    }

    public List<ReportInfo> listReports() {
        return registry.available();
    }

    public List<TopProductResponse> getTopProducts(ReportCriteria criteria) {
        return topProductReportGenerator.topProducts(criteria);
    }
}
