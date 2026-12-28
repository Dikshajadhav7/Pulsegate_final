package io.pulsegate.analytics.model;

import java.time.Instant;

public record ProbeResult(
        long endpointId,
        Instant timestamp,
        String status,
        Integer httpCode,
        Integer latencyMs,
        Integer responseSize) {
}
