package io.pulsegate.probe.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.pulsegate.probe.model.ProbeStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProbeClassifierTest {

    @ParameterizedTest(name = "http {0} expecting {1} in {2}ms -> {3}")
    @CsvSource({
            "200, 200, 120,  UP",
            "200, 200, 1000, UP",
            "200, 200, 1001, DEGRADED",
            "500, 200, 40,   DOWN",
            "500, 200, 5000, DOWN",
            "204, 200, 30,   DOWN",
            "301, 301, 30,   UP"
    })
    void classifiesByExpectedStatusThenLatency(int httpCode, int expected, long latencyMs, ProbeStatus status) {
        assertThat(ProbeClassifier.classify(httpCode, expected, latencyMs, 1000)).isEqualTo(status);
    }
}
