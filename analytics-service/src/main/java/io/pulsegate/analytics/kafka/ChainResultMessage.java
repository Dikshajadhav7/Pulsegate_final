package io.pulsegate.analytics.kafka;

import java.time.Instant;
import java.util.List;

public record ChainResultMessage(
        Long chainId,
        Long endpointId,
        Long workspaceId,
        Instant timestamp,
        String overallStatus,
        List<Step> steps) {

    public record Step(Integer stepOrder, String url, Integer status, Long latencyMs) {
    }

    public boolean isComplete() {
        return chainId != null && endpointId != null && workspaceId != null && timestamp != null && overallStatus != null;
    }
}
