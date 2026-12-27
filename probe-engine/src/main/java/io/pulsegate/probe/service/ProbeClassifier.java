package io.pulsegate.probe.service;

import io.pulsegate.probe.model.ProbeStatus;

public final class ProbeClassifier {

    private ProbeClassifier() {
    }

    /**
     * An unexpected status is DOWN even if it arrived quickly; a correct but
     * slow response is DEGRADED, because it still serves users and should not
     * burn error budget, but deserves attention before it becomes an outage.
     */
    public static ProbeStatus classify(int httpCode, int expectedStatus, long latencyMs, long degradedLatencyMs) {
        if (httpCode != expectedStatus) {
            return ProbeStatus.DOWN;
        }
        return latencyMs > degradedLatencyMs ? ProbeStatus.DEGRADED : ProbeStatus.UP;
    }
}
