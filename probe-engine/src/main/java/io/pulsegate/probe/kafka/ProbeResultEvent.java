package io.pulsegate.probe.kafka;

import java.time.Instant;

/** Contract for the probe.results topic. Field names are part of the public schema. */
public record ProbeResultEvent(
        long endpointId,
        long workspaceId,
        Instant timestamp,
        String status,
        Integer httpCode,
        Long latencyMs,
        Integer responseSize) {
}
