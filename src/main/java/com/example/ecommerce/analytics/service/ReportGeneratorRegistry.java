package com.example.ecommerce.analytics.service;

import com.example.ecommerce.analytics.dto.ReportInfo;
import com.example.ecommerce.analytics.service.template.AbstractReportGenerator;
import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects every AbstractReportGenerator bean by its reportKey.
 * Adding a report = adding one @Component subclass; nothing else changes (Open/Closed Principle),
 * same idea as PaymentGatewayFactory and NotificationSenderFactory.
 */
@Component
public class ReportGeneratorRegistry {

    private final Map<String, AbstractReportGenerator<?>> generators = new LinkedHashMap<>();

    public ReportGeneratorRegistry(List<AbstractReportGenerator<?>> generatorList) {
        for (AbstractReportGenerator<?> generator : generatorList) {
            AbstractReportGenerator<?> previous = generators.put(generator.reportKey(), generator);
            if (previous != null) {
                throw new IllegalStateException("Duplicate report key: " + generator.reportKey());
            }
        }
    }

    public AbstractReportGenerator<?> get(String reportKey) {
        AbstractReportGenerator<?> generator = generators.get(reportKey);
        if (generator == null) {
            throw new BusinessException(ErrorCode.REPORT_NOT_FOUND, "Unknown report: " + reportKey);
        }
        return generator;
    }

    public List<ReportInfo> available() {
        return generators.values().stream()
                .map(g -> new ReportInfo(g.reportKey(), g.reportName()))
                .toList();
    }
}
