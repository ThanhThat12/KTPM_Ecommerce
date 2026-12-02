package com.example.ecommerce.analytics.dto;

import java.time.Instant;
import java.util.Map;

/**
 * Common envelope for every report produced by AbstractReportGenerator.
 * {@code from}/{@code to} are null when the report covers all time.
 */
public record ReportResponse(
        String reportKey,
        String reportName,
        Instant generatedAt,
        Instant from,
        Instant to,
        Map<String, Object> metrics
) {
}
