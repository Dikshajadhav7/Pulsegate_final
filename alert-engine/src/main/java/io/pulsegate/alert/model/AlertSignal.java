package io.pulsegate.alert.model;

import java.time.Instant;

/**
 * One observation about an endpoint, normalised from whichever topic it came
 * from. Fields that do not apply to the source are null.
 */
public record AlertSignal(
        Source source,
        long endpointId,
        long workspaceId,
        Instant observedAt,
        String status,
        Integer httpCode,
        Long latencyMs,
        Double burnRate,
        Boolean burnThresholdExceeded) {

    public enum Source {
        PROBE,
        CHAIN,
        BURN_RATE
    }

    public static AlertSignal probe(long endpointId, long workspaceId, Instant observedAt, String status, Integer httpCode, Long latencyMs) {
        return new AlertSignal(Source.PROBE, endpointId, workspaceId, observedAt, status, httpCode, latencyMs, null, null);
    }

    public static AlertSignal chain(long endpointId, long workspaceId, Instant observedAt, String overallStatus) {
        return new AlertSignal(Source.CHAIN, endpointId, workspaceId, observedAt, overallStatus, null, null, null, null);
    }

    public static AlertSignal burnRate(long endpointId, long workspaceId, Instant observedAt, Double burnRate, boolean thresholdExceeded) {
        return new AlertSignal(Source.BURN_RATE, endpointId, workspaceId, observedAt, null, null, null, burnRate, thresholdExceeded);
    }
}
