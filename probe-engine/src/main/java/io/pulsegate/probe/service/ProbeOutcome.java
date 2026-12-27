package io.pulsegate.probe.service;

import java.time.Instant;

import io.pulsegate.probe.model.ProbeStatus;

/**
 * @param httpCode     null when no HTTP response was received
 * @param latencyMs    null when the request never completed
 * @param failureReason machine-readable cause for DOWN results without a
 *                     response, such as TIMEOUT or CONNECTION_FAILED
 */
public record ProbeOutcome(
        Instant timestamp,
        ProbeStatus status,
        Integer httpCode,
        Long latencyMs,
        Integer responseSize,
        String body,
        String failureReason) {

    public static ProbeOutcome failed(Instant timestamp, String failureReason, Long latencyMs) {
        return new ProbeOutcome(timestamp, ProbeStatus.DOWN, null, latencyMs, null, null, failureReason);
    }

    public boolean succeeded() {
        return status != ProbeStatus.DOWN;
    }
}
