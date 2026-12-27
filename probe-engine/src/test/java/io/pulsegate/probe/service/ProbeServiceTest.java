package io.pulsegate.probe.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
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
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.pulsegate.probe.client.ProbeRequest;
import io.pulsegate.probe.client.ProbeResponse;
import io.pulsegate.probe.client.ResilientProbeExecutor;
import io.pulsegate.probe.config.ProbeProperties;
import io.pulsegate.probe.kafka.ProbeResultEvent;
import io.pulsegate.probe.kafka.ProbeResultProducer;
import io.pulsegate.probe.model.Endpoint;
import io.pulsegate.probe.model.ProbeStatus;
import io.pulsegate.probe.repository.EndpointRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.unit.DataSize;

class ProbeServiceTest {

    private static final Instant NOW = Instant.parse("2025-01-15T10:30:00.123456Z");

    private final ResilientProbeExecutor executor = mock(ResilientProbeExecutor.class);
    private final ProbeResultProducer producer = mock(ProbeResultProducer.class);
    private ProbeService probeService;

    @BeforeEach
    void setUp() {
        ProbeProperties properties = new ProbeProperties(Duration.ofSeconds(5), Duration.ofSeconds(10), 1000,
                DataSize.ofMegabytes(1), false, "test", null);
        probeService = new ProbeService(mock(EndpointRepository.class), mock(EndpointService.class), executor, producer,
                properties, new SimpleMeterRegistry(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void publishesTheDocumentedProbeResultContract() throws Exception {
        when(executor.execute(anyLong(), any())).thenReturn(response(200, 142));

        ProbeOutcome outcome = probeService.probeAndPublish(endpoint());

        ArgumentCaptor<ProbeResultEvent> published = ArgumentCaptor.forClass(ProbeResultEvent.class);
        verify(producer).publishProbeResult(published.capture());
        assertThat(published.getValue()).isEqualTo(new ProbeResultEvent(
                123L, 1L, Instant.parse("2025-01-15T10:30:00.123Z"), "UP", 200, 142L, 1024));
        assertThat(outcome.status()).isEqualTo(ProbeStatus.UP);
    }

    @Test
    void reportsTimeoutsAsDownWithTheTimeoutAsLatency() throws Exception {
        when(executor.execute(anyLong(), any())).thenThrow(new HttpTimeoutException("request timed out"));

        ProbeOutcome outcome = probeService.probe(123L, request(), 200);

        assertThat(outcome.status()).isEqualTo(ProbeStatus.DOWN);
        assertThat(outcome.failureReason()).isEqualTo("TIMEOUT");
        assertThat(outcome.latencyMs()).isEqualTo(10_000L);
        assertThat(outcome.httpCode()).isNull();
    }

    @Test
    void reportsConnectionFailuresAndOpenCircuitsDistinctly() throws Exception {
        when(executor.execute(anyLong(), any()))
                .thenThrow(new ConnectException("refused"))
                .thenThrow(CallNotPermittedException.createCallNotPermittedException(CircuitBreaker.ofDefaults("probe-target-123")));

        assertThat(probeService.probe(123L, request(), 200).failureReason()).isEqualTo("CONNECTION_FAILED");
        assertThat(probeService.probe(123L, request(), 200).failureReason()).isEqualTo("CIRCUIT_OPEN");
    }

    @Test
    void unexpectedStatusIsDownEvenWhenFast() throws Exception {
        when(executor.execute(anyLong(), any())).thenReturn(response(503, 12));

        ProbeOutcome outcome = probeService.probe(123L, request(), 200);

        assertThat(outcome.status()).isEqualTo(ProbeStatus.DOWN);
        assertThat(outcome.httpCode()).isEqualTo(503);
    }

    private static ProbeResponse response(int status, long latencyMs) {
        return new ProbeResponse(status, latencyMs, 1024, "{}", HttpHeaders.of(Map.of(), (name, value) -> true));
    }

    private static ProbeRequest request() {
        return new ProbeRequest("https://api.example.com/health", "GET", Map.of());
    }

    private static Endpoint endpoint() {
        Endpoint endpoint = new Endpoint(1L, new Endpoint.EndpointSpec(
                "API", "https://api.example.com/health", "GET", 5, null, 200, null), NOW);
        ReflectionTestUtils.setField(endpoint, "id", 123L);
        return endpoint;
    }
}
