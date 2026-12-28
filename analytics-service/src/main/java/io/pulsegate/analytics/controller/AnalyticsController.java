package io.pulsegate.analytics.controller;

import java.time.Instant;
import java.util.List;

import io.pulsegate.analytics.dto.AnalyticsDtos;
import io.pulsegate.analytics.model.ChainResult;
import io.pulsegate.analytics.model.ProbeResult;
import io.pulsegate.analytics.service.AnalyticsService;
import io.pulsegate.common.security.CallerIdentity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/results")
    public List<ProbeResult> results(
            @RequestParam long endpointId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            CallerIdentity caller) {
        return analyticsService.results(endpointId, from, to, caller);
    }

    @GetMapping("/trends")
    public AnalyticsDtos.Trends trends(
            @RequestParam long endpointId,
            @RequestParam(defaultValue = "24h") String period,
            CallerIdentity caller) {
        return analyticsService.trends(endpointId, period, caller);
    }

    @GetMapping("/series")
    public List<AnalyticsDtos.SeriesPoint> series(
            @RequestParam long endpointId,
            @RequestParam(defaultValue = "24h") String period,
            @RequestParam(required = false) String bucket,
            CallerIdentity caller) {
        return analyticsService.series(endpointId, period, bucket, caller);
    }

    @GetMapping("/summary")
    public List<AnalyticsDtos.EndpointSummary> summary(@RequestParam long workspaceId, CallerIdentity caller) {
        return analyticsService.workspaceSummary(workspaceId, caller);
    }

    @GetMapping("/chains")
    public List<ChainResult> chains(
            @RequestParam long endpointId,
            @RequestParam(defaultValue = "20") int limit,
            CallerIdentity caller) {
        return analyticsService.chainResults(endpointId, limit, caller);
    }
}
