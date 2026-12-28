package io.pulsegate.analytics.model;

import java.time.Instant;
import java.util.List;

import io.pulsegate.analytics.kafka.ChainResultMessage;

public record ChainResult(
        long chainId,
        long endpointId,
        Instant timestamp,
        String overallStatus,
        List<ChainResultMessage.Step> steps) {
}
