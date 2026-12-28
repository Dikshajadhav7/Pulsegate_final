package io.pulsegate.probe.service;

import java.net.http.HttpHeaders;
import java.time.Instant;

import io.pulsegate.probe.model.ProbeStatus;

/**
 * @param httpCode      null when no HTTP response was received
 * @param latencyMs     null when the request never completed
 * @param body          truncated response body, kept only for extraction
 * @param headers       response headers, kept only for extraction
 * @param failureReason machine-readable cause for DOWN results without a
 *                      response, such as TIMEOUT or CONNECTION_FAILED
 */
public record ProbeOutcome(
        Instant timestamp,
        ProbeStatus status,
        Integer httpCode,
        Long latencyMs,
        Integer responseSize,
        String body,
        HttpHeaders headers,
        String failureReason) {

    public static ProbeOutcome failed(Instant timestamp, String failureReason, Long latencyMs) {
        return new ProbeOutcome(timestamp, ProbeStatus.DOWN, null, latencyMs, null, null, null, failureReason);
    }

    public boolean succeeded() {
        return status != ProbeStatus.DOWN;
    }
}
