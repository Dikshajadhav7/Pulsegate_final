package io.pulsegate.probe.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.http.HttpHeaders;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import io.pulsegate.probe.client.ProbeRequest;
import io.pulsegate.probe.kafka.ChainResultEvent;
import io.pulsegate.probe.model.ChainStep;
import io.pulsegate.probe.model.Endpoint;
import io.pulsegate.probe.model.ProbeStatus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class ChainProbeServiceTest {

    private static final Instant NOW = Instant.parse("2025-01-15T10:30:05Z");

    private final TargetProber prober = mock(TargetProber.class);
    private final ChainProbeService chainProbeService = new ChainProbeService(prober, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void passesExtractedValuesIntoLaterStepsAndReportsEachStep() {
        Endpoint endpoint = endpoint("token=$.data.token");
        ProbeOutcome root = ok(200, 80L, "{\"data\":{\"token\":\"abc123\"}}", Map.of());
        ChainStep profile = new ChainStep(45L, 1, "https://api.example.com/users/me", "GET",
                "userId=$.id; requestId=header:X-Request-Id", Map.of("Authorization", "Bearer {{token}}"), 200);
        ChainStep orders = new ChainStep(45L, 2, "https://api.example.com/users/{{userId}}/orders", "GET",
                null, Map.of("X-Correlation-Id", "{{requestId}}"), 200);
        when(prober.probe(eq("probe-target-45-step-1"), any(), anyInt()))
                .thenReturn(ok(200, 62L, "{\"id\":7}", Map.of("X-Request-Id", List.of("req-9"))));
        when(prober.probe(eq("probe-target-45-step-2"), any(), anyInt()))
                .thenReturn(ok(200, 51L, "[]", Map.of()));

        ChainResultEvent result = chainProbeService.run(endpoint, root, List.of(profile, orders));

        ArgumentCaptor<ProbeRequest> stepOneRequest = ArgumentCaptor.forClass(ProbeRequest.class);
        verify(prober).probe(eq("probe-target-45-step-1"), stepOneRequest.capture(), eq(200));
        assertThat(stepOneRequest.getValue().headers()).containsEntry("Authorization", "Bearer abc123");

        ArgumentCaptor<ProbeRequest> stepTwoRequest = ArgumentCaptor.forClass(ProbeRequest.class);
        verify(prober).probe(eq("probe-target-45-step-2"), stepTwoRequest.capture(), eq(200));
        assertThat(stepTwoRequest.getValue().url()).isEqualTo("https://api.example.com/users/7/orders");
        assertThat(stepTwoRequest.getValue().headers()).containsEntry("X-Correlation-Id", "req-9");

        assertThat(result.overallStatus()).isEqualTo("PASS");
        assertThat(result.chainId()).isEqualTo(45L);
        assertThat(result.steps()).containsExactly(
                new ChainResultEvent.Step(1, "https://api.example.com/users/me", 200, 62L),
                new ChainResultEvent.Step(2, "https://api.example.com/users/{{userId}}/orders", 200, 51L));
    }

    @Test
    void stopsAtTheFirstFailingStep() {
        ChainStep first = new ChainStep(45L, 1, "https://api.example.com/a", "GET", null, null, 200);
        ChainStep second = new ChainStep(45L, 2, "https://api.example.com/b", "GET", null, null, 200);
        when(prober.probe(eq("probe-target-45-step-1"), any(), anyInt()))
                .thenReturn(new ProbeOutcome(NOW, ProbeStatus.DOWN, 500, 30L, 0, "", null, null));

        ChainResultEvent result = chainProbeService.run(endpoint(null), ok(200, 10L, "{}", Map.of()), List.of(first, second));

        assertThat(result.overallStatus()).isEqualTo("FAIL");
        assertThat(result.steps()).containsExactly(new ChainResultEvent.Step(1, "https://api.example.com/a", 500, 30L));
        verify(prober, never()).probe(eq("probe-target-45-step-2"), any(), anyInt());
    }

    @Test
    void failsAStepWhoseVariableWasNeverExtractedWithoutCallingIt() {
        ChainStep step = new ChainStep(45L, 1, "https://api.example.com/{{missing}}", "GET", null, null, 200);

        ChainResultEvent result = chainProbeService.run(endpoint(null), ok(200, 10L, "{}", Map.of()), List.of(step));

        assertThat(result.overallStatus()).isEqualTo("FAIL");
        assertThat(result.steps()).singleElement().satisfies(reported -> assertThat(reported.status()).isNull());
        verify(prober, never()).probe(anyString(), any(), anyInt());
    }

    @Test
    void doesNotRunStepsWhenTheRootEndpointIsDown() {
        ChainStep step = new ChainStep(45L, 1, "https://api.example.com/a", "GET", null, null, 200);

        ChainResultEvent result = chainProbeService.run(endpoint(null), ProbeOutcome.failed(NOW, "TIMEOUT", 10_000L), List.of(step));

        assertThat(result.overallStatus()).isEqualTo("FAIL");
        assertThat(result.steps()).isEmpty();
        verify(prober, never()).probe(anyString(), any(), anyInt());
    }

    private static ProbeOutcome ok(int status, long latencyMs, String body, Map<String, List<String>> headers) {
        return new ProbeOutcome(NOW, ProbeStatus.UP, status, latencyMs, body.length(), body,
                HttpHeaders.of(headers, (name, value) -> true), null);
    }

    private static Endpoint endpoint(String extractor) {
        Endpoint endpoint = new Endpoint(1L, new Endpoint.EndpointSpec(
                "Auth", "https://api.example.com/auth", "POST", 5, null, 200, extractor), NOW);
        ReflectionTestUtils.setField(endpoint, "id", 45L);
        return endpoint;
    }
}
