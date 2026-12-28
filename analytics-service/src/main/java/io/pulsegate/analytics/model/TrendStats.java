package io.pulsegate.analytics.model;

/**
 * Latency figures are null when the window holds no completed requests,
 * which is different from a latency of zero.
 */
public record TrendStats(
        long totalChecks,
        long healthyChecks,
        Double avgLatency,
        Double p50,
        Double p95,
        Double p99) {

    /** DEGRADED counts as up: the service answered correctly, only slowly. */
    public Double uptimePercent() {
        return totalChecks == 0 ? null : healthyChecks * 100.0 / totalChecks;
    }
}
