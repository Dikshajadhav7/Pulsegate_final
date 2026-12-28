package io.pulsegate.analytics.kafka;

import java.time.Instant;

/** Contract for the sla.burnrate topic. */
public record BurnRateEvent(
        long policyId,
        long endpointId,
        long workspaceId,
        Instant computedAt,
        Double burnRate,
        boolean thresholdExceeded,
        double errorBudgetPercent,
        int periodHours) {
}
