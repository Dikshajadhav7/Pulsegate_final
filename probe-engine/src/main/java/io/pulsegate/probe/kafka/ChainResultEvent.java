package io.pulsegate.probe.kafka;

import java.time.Instant;
import java.util.List;

/**
 * Contract for the chain.results topic. A chain belongs to exactly one root
 * endpoint and has no table of its own, so chainId carries the root
 * endpoint's id.
 */
public record ChainResultEvent(
        long chainId,
        long endpointId,
        long workspaceId,
        Instant timestamp,
        String overallStatus,
        List<Step> steps) {

    /**
     * @param url    the step's URL template, not the rendered URL, so that
     *               tokens substituted into query strings never reach Kafka
     * @param status HTTP status, or null when the step got no response
     */
    public record Step(int stepOrder, String url, Integer status, Long latencyMs) {
    }
}
