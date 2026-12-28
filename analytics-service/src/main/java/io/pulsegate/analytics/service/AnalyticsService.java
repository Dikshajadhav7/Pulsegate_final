package io.pulsegate.analytics.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import io.pulsegate.analytics.dto.AnalyticsDtos;
import io.pulsegate.analytics.model.ChainResult;
import io.pulsegate.analytics.model.ProbeResult;
import io.pulsegate.analytics.model.TrendStats;
import io.pulsegate.analytics.repository.ChainResultRepository;
import io.pulsegate.analytics.repository.ProbeResultRepository;
import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.common.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AnalyticsService {

    private static final int MAX_RESULTS = 5000;
    private static final Duration SUMMARY_WINDOW = Duration.ofHours(24);
    private static final Duration SPARKLINE_BUCKET = Duration.ofHours(1);

    private final ProbeResultRepository probeResultRepository;
    private final ChainResultRepository chainResultRepository;
    private final Clock clock;

    public AnalyticsService(ProbeResultRepository probeResultRepository, ChainResultRepository chainResultRepository, Clock clock) {
        this.probeResultRepository = probeResultRepository;
        this.chainResultRepository = chainResultRepository;
        this.clock = clock;
    }

    public List<ProbeResult> results(long endpointId, Instant from, Instant to, CallerIdentity caller) {
        Instant end = to == null ? clock.instant() : to;
        Instant start = from == null ? end.minus(SUMMARY_WINDOW) : from;
        if (!start.isBefore(end)) {
            throw ApiException.badRequest("from must be before to");
        }
        if (Duration.between(start, end).compareTo(TimeWindows.MAX_WINDOW) > 0) {
            throw ApiException.badRequest("Range may not exceed 90 days");
        }
        if (!isVisible(endpointId, caller)) {
            return List.of();
        }
        return probeResultRepository.findBetween(endpointId, start, end, MAX_RESULTS);
    }

    public AnalyticsDtos.Trends trends(long endpointId, String period, CallerIdentity caller) {
        Duration window = TimeWindows.parse(period);
        TrendStats stats = isVisible(endpointId, caller)
                ? probeResultRepository.trends(endpointId, clock.instant().minus(window))
                : new TrendStats(0, 0, null, null, null, null);
        return new AnalyticsDtos.Trends(endpointId, period, stats.avgLatency(), stats.p50(), stats.p95(), stats.p99(),
                stats.uptimePercent(), stats.totalChecks());
    }

    public List<AnalyticsDtos.SeriesPoint> series(long endpointId, String period, String bucket, CallerIdentity caller) {
        Duration window = TimeWindows.parse(period);
        Duration bucketWidth = bucket == null ? TimeWindows.defaultBucket(window) : TimeWindows.parse(bucket);
        if (window.dividedBy(bucketWidth) > 2000) {
            throw ApiException.badRequest("Bucket too small for the requested period");
        }
        if (!isVisible(endpointId, caller)) {
            return List.of();
        }
        return probeResultRepository.series(endpointId, clock.instant().minus(window), bucketWidth).stream()
                .map(point -> new AnalyticsDtos.SeriesPoint(
                        point.bucketStart(), point.checks(), point.failures(), point.avgLatency(), point.p95()))
                .toList();
    }

    /**
     * One round trip for the overview page: latest status, 24 hour uptime and
     * an hourly latency sparkline for every endpoint in the workspace.
     * Endpoints with no results in the window are absent, which the
     * dashboard shows as awaiting first check.
     */
    public List<AnalyticsDtos.EndpointSummary> workspaceSummary(long workspaceId, CallerIdentity caller) {
        caller.requireWorkspace(workspaceId);
        Instant since = clock.instant().minus(SUMMARY_WINDOW);
        Map<Long, List<AnalyticsDtos.SparkPoint>> sparklines = probeResultRepository
                .workspaceSparklines(workspaceId, since, SPARKLINE_BUCKET).stream()
                .collect(Collectors.groupingBy(
                        ProbeResultRepository.SparklinePoint::endpointId,
                        Collectors.mapping(point -> new AnalyticsDtos.SparkPoint(point.bucketStart(), point.avgLatency()),
                                Collectors.toList())));
        return probeResultRepository.workspaceSummary(workspaceId, since).stream()
                .map(window -> new AnalyticsDtos.EndpointSummary(
                        window.endpointId(),
                        window.lastStatus(),
                        window.lastLatencyMs(),
                        window.lastCheckedAt(),
                        window.totalChecks() == 0 ? null : window.healthyChecks() * 100.0 / window.totalChecks(),
                        window.avgLatency(),
                        window.totalChecks(),
                        sparklines.getOrDefault(window.endpointId(), List.of())))
                .toList();
    }

    public List<ChainResult> chainResults(long endpointId, int limit, CallerIdentity caller) {
        if (!isVisible(endpointId, caller)) {
            return List.of();
        }
        return chainResultRepository.findLatest(endpointId, Math.min(Math.max(limit, 1), 200));
    }

    /**
     * An endpoint with no stored results has no known workspace yet; answering
     * with an empty result reveals nothing, so it is treated as invisible
     * rather than as an error.
     */
    public boolean isVisible(long endpointId, CallerIdentity caller) {
        Optional<Long> workspaceId = probeResultRepository.findWorkspaceId(endpointId);
        if (workspaceId.isEmpty()) {
            return false;
        }
        if (!caller.workspaceIds().contains(workspaceId.get())) {
            throw ApiException.notFound("Endpoint", endpointId);
        }
        return true;
    }
}
