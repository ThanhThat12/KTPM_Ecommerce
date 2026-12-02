package com.example.ecommerce.analytics.service.template;

import com.example.ecommerce.analytics.dto.ReportCriteria;
import com.example.ecommerce.analytics.dto.ReportResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Template Method Pattern: defines the fixed skeleton of report generation.
 * <pre>
 *   generate(criteria)                 (final - subclasses cannot change the order of steps)
 *     1. fetchRawData(criteria)        abstract  - where does the data come from?
 *     2. filter(rawData, criteria)     hook      - optional, default keeps everything
 *     3. aggregateMetrics(data, ...)   abstract  - how are the numbers computed?
 *     4. wrap into ReportResponse      fixed     - same envelope for every report
 * </pre>
 */
public abstract class AbstractReportGenerator<T> {

    public final ReportResponse generate(ReportCriteria criteria) {
        List<T> rawData = fetchRawData(criteria);
        List<T> data = filter(rawData, criteria);
        Map<String, Object> metrics = aggregateMetrics(data, criteria);
        return new ReportResponse(reportKey(), reportName(), Instant.now(), criteria.from(), criteria.to(), metrics);
    }

    /** URL-friendly identifier, e.g. "revenue". Used by ReportGeneratorRegistry. */
    public abstract String reportKey();

    /** Human readable name shown in the response. */
    public abstract String reportName();

    protected abstract List<T> fetchRawData(ReportCriteria criteria);

    /** Hook method: subclasses may override to drop records before aggregation. */
    protected List<T> filter(List<T> rawData, ReportCriteria criteria) {
        return rawData;
    }

    protected abstract Map<String, Object> aggregateMetrics(List<T> data, ReportCriteria criteria);
}
