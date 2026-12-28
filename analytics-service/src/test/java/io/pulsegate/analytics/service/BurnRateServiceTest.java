package io.pulsegate.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.pulsegate.analytics.kafka.BurnRateEvent;
import io.pulsegate.analytics.kafka.BurnRateProducer;
import io.pulsegate.analytics.model.BurnRate;
import io.pulsegate.analytics.model.SlaPolicy;
import io.pulsegate.analytics.repository.BurnRateRepository;
import io.pulsegate.analytics.repository.ProbeResultRepository;
import io.pulsegate.analytics.repository.SlaPolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class BurnRateServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-01T12:00:30Z");
    private static final BurnRateCalculator.WindowCounts HEALTHY = new BurnRateCalculator.WindowCounts(5, 0, 60, 0, 10_000, 3);
    private static final BurnRateCalculator.WindowCounts FAILING = new BurnRateCalculator.WindowCounts(5, 5, 60, 30, 10_000, 40);

    private final SlaPolicyRepository policyRepository = mock(SlaPolicyRepository.class);
    private final BurnRateRepository burnRateRepository = mock(BurnRateRepository.class);
    private final ProbeResultRepository probeResultRepository = mock(ProbeResultRepository.class);
    private final BurnRateProducer producer = mock(BurnRateProducer.class);

    private BurnRateService service;
    private SlaPolicy policy;

    @BeforeEach
    void setUp() {
        service = new BurnRateService(policyRepository, burnRateRepository, probeResultRepository,
                mock(SlaPolicyService.class), producer, Clock.fixed(NOW, ZoneOffset.UTC), new SimpleMeterRegistry());
        policy = new SlaPolicy(7L, 42L, 0.1, 720, NOW.minusSeconds(86_400));
        ReflectionTestUtils.setField(policy, "id", 3L);
        when(policyRepository.findAll()).thenReturn(List.of(policy));
    }

    @Test
    void publishesWhileInBreach() throws Exception {
        givenCounts(FAILING);
        givenPrevious(true);

        assertThat(service.computeAll()).isEqualTo(1);

        ArgumentCaptor<BurnRateEvent> event = ArgumentCaptor.forClass(BurnRateEvent.class);
        verify(producer).publish(event.capture());
        assertThat(event.getValue().thresholdExceeded()).isTrue();
        assertThat(event.getValue().burnRate()).isEqualTo(500.0);
        assertThat(event.getValue().policyId()).isEqualTo(3L);
        assertThat(event.getValue().workspaceId()).isEqualTo(7L);
        assertThat(event.getValue().errorBudgetPercent()).isEqualTo(0.1);
        assertThat(event.getValue().periodHours()).isEqualTo(720);
        assertThat(event.getValue().computedAt()).isEqualTo(NOW);
    }

    @Test
    void publishesOnceOnRecoverySoTheAlertCanResolve() throws Exception {
        givenCounts(HEALTHY);
        givenPrevious(true);

        assertThat(service.computeAll()).isEqualTo(1);

        ArgumentCaptor<BurnRateEvent> event = ArgumentCaptor.forClass(BurnRateEvent.class);
        verify(producer).publish(event.capture());
        assertThat(event.getValue().thresholdExceeded()).isFalse();
    }

    @Test
    void staysQuietWhileHealthy() throws Exception {
        givenCounts(HEALTHY);
        givenPrevious(false);

        assertThat(service.computeAll()).isZero();
        verify(producer, never()).publish(any());
    }

    @Test
    void recordsEveryEvaluation() {
        givenCounts(HEALTHY);
        when(burnRateRepository.findFirstByPolicyIdOrderByComputedAtDesc(3L)).thenReturn(Optional.empty());

        service.computeAll();

        ArgumentCaptor<BurnRate> stored = ArgumentCaptor.forClass(BurnRate.class);
        verify(burnRateRepository).save(stored.capture());
        assertThat(stored.getValue().getPolicyId()).isEqualTo(3L);
        assertThat(stored.getValue().getComputedAt()).isEqualTo(NOW);
        assertThat(stored.getValue().getBurnRate()).isZero();
        assertThat(stored.getValue().isThresholdExceeded()).isFalse();
    }

    @Test
    void scopesCountsToThePolicyWorkspaceAndPeriod() {
        givenCounts(HEALTHY);

        service.computeAll();

        verify(probeResultRepository).windowCounts(7L, 42L,
                NOW.minus(BurnRateCalculator.SHORT_WINDOW),
                NOW.minus(BurnRateCalculator.LONG_WINDOW),
                NOW.minusSeconds(720L * 3600));
    }

    @Test
    void oneFailingPolicyDoesNotStopTheOthers() throws Exception {
        SlaPolicy broken = new SlaPolicy(7L, 99L, 1.0, 24, NOW);
        ReflectionTestUtils.setField(broken, "id", 4L);
        when(policyRepository.findAll()).thenReturn(List.of(broken, policy));
        when(probeResultRepository.windowCounts(anyLong(), eq(99L), any(), any(), any()))
                .thenThrow(new IllegalStateException("connection reset"));
        when(probeResultRepository.windowCounts(anyLong(), eq(42L), any(), any(), any())).thenReturn(FAILING);
        givenPrevious(false);

        assertThat(service.computeAll()).isEqualTo(1);
    }

    private void givenCounts(BurnRateCalculator.WindowCounts counts) {
        when(probeResultRepository.windowCounts(anyLong(), anyLong(), any(), any(), any())).thenReturn(counts);
    }

    private void givenPrevious(boolean exceeded) {
        when(burnRateRepository.findFirstByPolicyIdOrderByComputedAtDesc(anyLong()))
                .thenReturn(Optional.of(new BurnRate(3L, NOW.minusSeconds(60), null, exceeded)));
    }
}
