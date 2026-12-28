package io.pulsegate.analytics.kafka;

import java.time.Instant;

/**
 * This service's own view of the probe.results contract. It is declared here
 * rather than shared with the producer so each side can evolve independently;
 * unknown fields are ignored by the configured ObjectMapper.
 */
public record ProbeResultMessage(
        Long endpointId,
        Long workspaceId,
        Instant timestamp,
        String status,
        Integer httpCode,
        Long latencyMs,
        Integer responseSize) {

    public boolean isComplete() {
        return endpointId != null && workspaceId != null && timestamp != null && status != null;
    }
}
