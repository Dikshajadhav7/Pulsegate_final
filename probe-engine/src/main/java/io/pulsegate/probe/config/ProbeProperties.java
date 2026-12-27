package io.pulsegate.probe.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix = "pulsegate.probe")
public record ProbeProperties(
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("10s") Duration requestTimeout,
        @DefaultValue("1000") long degradedLatencyMs,
        @DefaultValue("1MB") DataSize maxBodySize,
        @DefaultValue("false") boolean allowPrivateTargets,
        @DefaultValue("PulseGate-Probe/1.0") String userAgent,
        @DefaultValue Target target) {

    /**
     * Resilience settings applied to each monitored endpoint independently,
     * so one dead target never trips the breaker for another.
     */
    public record Target(
            @DefaultValue("2") int maxAttempts,
            @DefaultValue("250ms") Duration retryBackoff,
            @DefaultValue("10") int slidingWindowSize,
            @DefaultValue("5") int minimumNumberOfCalls,
            @DefaultValue("80") float failureRateThreshold,
            @DefaultValue("30s") Duration openStateDuration) {
    }
}
