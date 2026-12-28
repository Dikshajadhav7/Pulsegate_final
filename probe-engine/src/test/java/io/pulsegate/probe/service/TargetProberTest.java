package io.pulsegate.probe.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.net.http.HttpHeaders;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.pulsegate.probe.client.ProbeRequest;
import io.pulsegate.probe.client.ProbeResponse;
import io.pulsegate.probe.client.ResilientProbeExecutor;
import io.pulsegate.probe.config.ProbeProperties;
import io.pulsegate.probe.model.ProbeStatus;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class TargetProberTest {

    private static final Instant NOW = Instant.parse("2025-01-15T10:30:00.123456Z");

    private final ResilientProbeExecutor executor = mock(ResilientProbeExecutor.class);
    private final TargetProber prober = new TargetProber(executor,
            new ProbeProperties(Duration.ofSeconds(5), Duration.ofSeconds(10), 1000, DataSize.ofMegabytes(1), false, "test", null),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void truncatesTimestampsToMillisecondsForTheEventContract() throws Exception {
        when(executor.execute(anyString(), any())).thenReturn(response(200, 142));

        ProbeOutcome outcome = prober.probe("probe-target-1", request(), 200);

        assertThat(outcome.timestamp()).isEqualTo(Instant.parse("2025-01-15T10:30:00.123Z"));
        assertThat(outcome.status()).isEqualTo(ProbeStatus.UP);
    }

    @Test
    void reportsTimeoutsAsDownWithTheTimeoutAsLatency() throws Exception {
        when(executor.execute(anyString(), any())).thenThrow(new HttpTimeoutException("request timed out"));

        ProbeOutcome outcome = prober.probe("probe-target-1", request(), 200);

        assertThat(outcome.status()).isEqualTo(ProbeStatus.DOWN);
        assertThat(outcome.failureReason()).isEqualTo("TIMEOUT");
        assertThat(outcome.latencyMs()).isEqualTo(10_000L);
        assertThat(outcome.httpCode()).isNull();
    }

    @Test
    void reportsConnectionFailuresAndOpenCircuitsDistinctly() throws Exception {
        when(executor.execute(anyString(), any()))
                .thenThrow(new ConnectException("refused"))
                .thenThrow(CallNotPermittedException.createCallNotPermittedException(CircuitBreaker.ofDefaults("probe-target-1")));

        assertThat(prober.probe("probe-target-1", request(), 200).failureReason()).isEqualTo("CONNECTION_FAILED");
        assertThat(prober.probe("probe-target-1", request(), 200).failureReason()).isEqualTo("CIRCUIT_OPEN");
    }

    @Test
    void unexpectedStatusIsDownEvenWhenFast() throws Exception {
        when(executor.execute(anyString(), any())).thenReturn(response(503, 12));

        ProbeOutcome outcome = prober.probe("probe-target-1", request(), 200);

        assertThat(outcome.status()).isEqualTo(ProbeStatus.DOWN);
        assertThat(outcome.httpCode()).isEqualTo(503);
    }

    static ProbeResponse response(int status, long latencyMs) {
        return new ProbeResponse(status, latencyMs, 1024, "{}", HttpHeaders.of(Map.of(), (name, value) -> true));
    }

    private static ProbeRequest request() {
        return new ProbeRequest("https://api.example.com/health", "GET", Map.of());
    }
}
