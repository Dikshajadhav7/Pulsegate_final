package io.pulsegate.analytics.dto;

import java.time.Instant;
import java.util.List;

public final class AnalyticsDtos {

    private AnalyticsDtos() {
    }

    public record Trends(
            long endpointId,
            String period,
            Double avgLatency,
            Double p50,
            Double p95,
            Double p99,
            Double uptimePercent,
            long totalChecks) {
    }

    public record SeriesPoint(Instant timestamp, long checks, long failures, Double avgLatency, Double p95) {
    }

    public record SparkPoint(Instant timestamp, Double avgLatency) {
    }

    public record EndpointSummary(
            long endpointId,
            String lastStatus,
            Integer lastLatencyMs,
            Instant lastCheckedAt,
            Double uptimePercent,
            Double avgLatency,
            long totalChecks,
            List<SparkPoint> sparkline) {
    }
}
