package io.pulsegate.alert.kafka;

import java.time.Instant;

import io.pulsegate.alert.model.AlertSignal;

/**
 * This service's own view of the three topics it consumes, reduced to the
 * fields alerting reads. Declared here rather than shared with producers so
 * each side can evolve independently; unknown fields are ignored.
 */
public final class InboundMessages {

    private InboundMessages() {
    }

    public record ProbeResult(
            Long endpointId,
            Long workspaceId,
            Instant timestamp,
            String status,
            Integer httpCode,
            Long latencyMs) {

        boolean isComplete() {
            return endpointId != null && workspaceId != null && timestamp != null && status != null;
        }

        AlertSignal toSignal() {
            return AlertSignal.probe(endpointId, workspaceId, timestamp, status, httpCode, latencyMs);
        }
    }

    public record ChainResult(
            Long endpointId,
            Long workspaceId,
            Instant timestamp,
            String overallStatus) {

        boolean isComplete() {
            return endpointId != null && workspaceId != null && timestamp != null && overallStatus != null;
        }

        AlertSignal toSignal() {
            return AlertSignal.chain(endpointId, workspaceId, timestamp, overallStatus);
        }
    }

    public record BurnRate(
            Long policyId,
            Long endpointId,
            Long workspaceId,
            Instant computedAt,
            Double burnRate,
            Boolean thresholdExceeded) {

        boolean isComplete() {
            return endpointId != null && workspaceId != null && computedAt != null && thresholdExceeded != null;
        }

        AlertSignal toSignal() {
            return AlertSignal.burnRate(endpointId, workspaceId, computedAt, burnRate, thresholdExceeded);
        }
    }
}
