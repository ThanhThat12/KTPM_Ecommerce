package com.example.ecommerce.analytics.controller;

import com.example.ecommerce.analytics.dto.ReportCriteria;
import com.example.ecommerce.analytics.dto.ReportInfo;
import com.example.ecommerce.analytics.dto.ReportResponse;
import com.example.ecommerce.analytics.dto.TopProductResponse;
import com.example.ecommerce.analytics.service.AnalyticsService;
import com.example.ecommerce.common.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * ADMIN only (SecurityConfig: /api/analytics/**).
 * All report endpoints accept optional ?from=yyyy-MM-dd&to=yyyy-MM-dd (both inclusive).
 */
@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    /** Lists the keys of every available report, e.g. revenue, orders-by-status, top-products, revenue-timeline. */
    @GetMapping("/reports")
    public ResponseEntity<ApiResponse<List<ReportInfo>>> listReports() {
        return ResponseEntity.ok(ApiResponse.ok(analyticsService.listReports()));
    }

    /** Generic endpoint: GET /api/analytics/reports/revenue-timeline?from=2026-11-01&to=2026-11-30 */
    @GetMapping("/reports/{reportKey}")
    public ResponseEntity<ApiResponse<ReportResponse>> getReport(
            @PathVariable String reportKey,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Integer limit
    ) {
        return ResponseEntity.ok(ApiResponse.ok(analyticsService.getReport(reportKey, ReportCriteria.of(from, to, limit))));
    }

    // ---- Legacy endpoints kept so the current Admin dashboard keeps working ----

    @GetMapping("/revenue")
    public ResponseEntity<ApiResponse<ReportResponse>> getRevenueReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return ResponseEntity.ok(ApiResponse.ok(analyticsService.getReport("revenue", ReportCriteria.of(from, to, null))));
    }

    @GetMapping("/orders-by-status")
    public ResponseEntity<ApiResponse<ReportResponse>> getOrderStatusReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                analyticsService.getReport("orders-by-status", ReportCriteria.of(from, to, null))));
    }

    @GetMapping("/top-products")
    public ResponseEntity<ApiResponse<List<TopProductResponse>>> getTopProducts(
            @RequestParam(defaultValue = "10") int limit,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return ResponseEntity.ok(ApiResponse.ok(analyticsService.getTopProducts(ReportCriteria.of(from, to, limit))));
    }
}
