package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.analytics.dto.ReportResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Template Method: generate() fixes the steps, subclasses fill them in.
 * fetchRawData -> filter (hook, optional) -> aggregateMetrics -> ReportResponse
 */
public abstract class AbstractReportGenerator<T> {

    public final ReportResponse generate() {
        List<T> data = filter(fetchRawData());
        return new ReportResponse(reportName(), Instant.now(), aggregateMetrics(data));
    }

    protected abstract String reportName();

    protected abstract List<T> fetchRawData();

    /** Hook: keeps everything by default. */
    protected List<T> filter(List<T> rawData) {
        return rawData;
    }

    protected abstract Map<String, Object> aggregateMetrics(List<T> data);
}
