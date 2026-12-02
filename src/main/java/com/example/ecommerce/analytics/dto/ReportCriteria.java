package com.example.ecommerce.analytics.dto;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Input parameters shared by all reports.
 *
 * @param from  inclusive start instant, or null for "since the beginning"
 * @param to    exclusive end instant, or null for "until now"
 * @param limit max number of rows for ranking reports (top products)
 */
public record ReportCriteria(Instant from, Instant to, int limit) {

    /** Business time zone used to turn calendar dates into instants. */
    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public static final int DEFAULT_LIMIT = 10;
    public static final int MAX_LIMIT = 50;

    public static ReportCriteria allTime() {
        return new ReportCriteria(null, null, DEFAULT_LIMIT);
    }

    /**
     * Builds criteria from calendar dates selected in the UI.
     * Both dates are inclusive: from=2026-11-01&to=2026-11-30 covers the whole of November.
     */
    public static ReportCriteria of(LocalDate fromDate, LocalDate toDate, Integer limit) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "'from' date must not be after 'to' date");
        }
        Instant from = fromDate == null ? null : fromDate.atStartOfDay(ZONE).toInstant();
        Instant to = toDate == null ? null : toDate.plusDays(1).atStartOfDay(ZONE).toInstant();
        int safeLimit = limit == null ? DEFAULT_LIMIT : Math.min(Math.max(1, limit), MAX_LIMIT);
        return new ReportCriteria(from, to, safeLimit);
    }
}
