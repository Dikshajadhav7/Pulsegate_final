package io.pulsegate.alert.kafka;

import java.time.Instant;

/** Contracts for the topics this service produces. */
public final class OutboundEvents {

    private OutboundEvents() {
    }

    public record AlertFired(
            long incidentId,
            long ruleId,
            long endpointId,
            long workspaceId,
            String severity,
            String condition,
            Instant firedAt) {
    }

    public record AlertResolved(long incidentId, Instant resolvedAt) {
    }

    public record NotificationDeliveryFailed(
            long incidentId,
            String channel,
            String reason,
            Instant failedAt,
            int attempts) {
    }
}
