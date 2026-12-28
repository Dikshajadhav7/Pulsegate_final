package io.pulsegate.probe.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.pulsegate.probe.kafka.ChainResultEvent;
import io.pulsegate.probe.kafka.ProbeResultEvent;
import io.pulsegate.probe.kafka.ProbeResultProducer;
import io.pulsegate.probe.model.ChainStep;
import io.pulsegate.probe.model.Endpoint;
import io.pulsegate.probe.model.ProbeStatus;
import io.pulsegate.probe.repository.ChainStepRepository;
import io.pulsegate.probe.repository.EndpointRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class ProbeServiceTest {

    private static final Instant NOW = Instant.parse("2025-01-15T10:30:00.123Z");

    private final ChainStepRepository chainStepRepository = mock(ChainStepRepository.class);
    private final TargetProber targetProber = mock(TargetProber.class);
    private final ChainProbeService chainProbeService = mock(ChainProbeService.class);
    private final ProbeResultProducer producer = mock(ProbeResultProducer.class);
    private final ProbeService probeService = new ProbeService(mock(EndpointRepository.class), chainStepRepository,
            mock(EndpointService.class), targetProber, chainProbeService, producer, new SimpleMeterRegistry());

    @Test
    void publishesTheDocumentedProbeResultContract() throws Exception {
        when(targetProber.probe(anyString(), any(), anyInt()))
                .thenReturn(new ProbeOutcome(NOW, ProbeStatus.UP, 200, 142L, 1024, "{}", null, null));

        probeService.probeAndPublish(endpoint());

        ArgumentCaptor<ProbeResultEvent> published = ArgumentCaptor.forClass(ProbeResultEvent.class);
        verify(producer).publishProbeResult(published.capture());
        assertThat(published.getValue()).isEqualTo(new ProbeResultEvent(123L, 1L, NOW, "UP", 200, 142L, 1024));
        verify(producer, never()).publishChainResult(any());
    }

    @Test
    void runsAndPublishesTheChainWhenTheEndpointHasSteps() throws Exception {
        ProbeOutcome rootOutcome = new ProbeOutcome(NOW, ProbeStatus.UP, 200, 80L, 10, "{}", null, null);
        List<ChainStep> steps = List.of(new ChainStep(123L, 1, "https://api.example.com/data", "GET", null, null, 200));
        ChainResultEvent chainResult = new ChainResultEvent(123L, 123L, 1L, NOW, "PASS", List.of());
        when(targetProber.probe(anyString(), any(), anyInt())).thenReturn(rootOutcome);
        when(chainStepRepository.findByEndpointIdOrderByStepOrderAsc(123L)).thenReturn(steps);
        when(chainProbeService.run(any(), any(), any())).thenReturn(chainResult);

        probeService.probeAndPublish(endpoint());

        verify(chainProbeService).run(any(Endpoint.class), org.mockito.ArgumentMatchers.eq(rootOutcome), org.mockito.ArgumentMatchers.eq(steps));
        verify(producer).publishChainResult(chainResult);
    }

    private static Endpoint endpoint() {
        Endpoint endpoint = new Endpoint(1L, new Endpoint.EndpointSpec(
                "API", "https://api.example.com/health", "GET", 5, null, 200, null), NOW);
        ReflectionTestUtils.setField(endpoint, "id", 123L);
        return endpoint;
    }
}
