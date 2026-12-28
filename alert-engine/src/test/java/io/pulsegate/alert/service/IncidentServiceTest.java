package io.pulsegate.alert.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import io.pulsegate.alert.model.AlertCondition;
import io.pulsegate.alert.model.AlertRule;
import io.pulsegate.alert.model.AlertSignal;
import io.pulsegate.alert.model.Incident;
import io.pulsegate.alert.model.IncidentEvent;
import io.pulsegate.alert.model.Severity;
import io.pulsegate.alert.repository.IncidentEventRepository;
import io.pulsegate.alert.repository.IncidentRepository;
import io.pulsegate.alert.repository.RuleStateRepository;
import io.pulsegate.alert.service.AlertEvaluationService.RuleDecision;
import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.common.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

class IncidentServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-01T12:00:00Z");
    private static final CallerIdentity CALLER =
            new CallerIdentity(CallerIdentity.AuthType.USER, 9L, "ops@example.com", null, Set.of(7L));

    private final IncidentRepository incidentRepository = mock(IncidentRepository.class);
    private final IncidentEventRepository eventRepository = mock(IncidentEventRepository.class);
    private final RuleStateRepository ruleStateRepository = mock(RuleStateRepository.class);
    private final CascadingFailureService cascadingFailureService = mock(CascadingFailureService.class);
    private final List<Object> published = new ArrayList<>();
    private final List<IncidentEvent> timeline = new ArrayList<>();

    private IncidentService service;
    private AlertRule rule;

    @BeforeEach
    void setUp() {
        ApplicationEventPublisher publisher = published::add;
        service = new IncidentService(incidentRepository, eventRepository, ruleStateRepository, cascadingFailureService,
                publisher, Clock.fixed(NOW.plusSeconds(600), ZoneOffset.UTC));
        rule = new AlertRule(7L, new AlertRule.RuleSpec(42L, AlertCondition.LATENCY, 1000, 1, Severity.CRITICAL, true), NOW);
        ReflectionTestUtils.setField(rule, "id", 3L);
        when(incidentRepository.save(any(Incident.class))).thenAnswer(invocation -> {
            Incident incident = invocation.getArgument(0);
            ReflectionTestUtils.setField(incident, "id", 100L);
            return incident;
        });
        when(eventRepository.save(any(IncidentEvent.class))).thenAnswer(invocation -> {
            timeline.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });
        when(incidentRepository.findOpenByRuleId(3L)).thenReturn(Optional.empty());
        when(cascadingFailureService.findRootCause(7L, 42L)).thenReturn(Optional.empty());
    }

    @Test
    void firstFiringOpensAndAnnouncesAnIncident() {
        service.apply(List.of(decision(RuleDecision.Outcome.FIRING)));

        assertThat(published).singleElement().isInstanceOfSatisfying(IncidentLifecycleEvent.Fired.class, fired -> {
            assertThat(fired.incidentId()).isEqualTo(100L);
            assertThat(fired.condition()).isEqualTo("LATENCY>1000");
            assertThat(fired.severity()).isEqualTo(Severity.CRITICAL);
            assertThat(fired.firedAt()).isEqualTo(NOW);
        });
        assertThat(timeline).extracting(IncidentEvent::getType).containsExactly(IncidentEvent.Type.OPENED);
    }

    @Test
    void furtherFiringOnAnOpenIncidentChangesNothing() {
        Incident open = openIncident(null);
        when(incidentRepository.findOpenByRuleId(3L)).thenReturn(Optional.of(open));

        service.apply(List.of(decision(RuleDecision.Outcome.FIRING)));

        assertThat(published).isEmpty();
        assertThat(timeline).isEmpty();
        verify(incidentRepository, never()).save(any());
    }

    @Test
    void failureBehindAFiringUpstreamIsRecordedButNotAnnounced() {
        Incident upstream = openIncident(null);
        ReflectionTestUtils.setField(upstream, "id", 55L);
        ReflectionTestUtils.setField(upstream, "endpointId", 10L);
        when(cascadingFailureService.findRootCause(7L, 42L)).thenReturn(Optional.of(upstream));

        service.apply(List.of(decision(RuleDecision.Outcome.FIRING)));

        assertThat(published).isEmpty();
        assertThat(timeline).extracting(IncidentEvent::getType)
                .containsExactly(IncidentEvent.Type.OPENED, IncidentEvent.Type.SUPPRESSED);
        assertThat(timeline.get(1).getDetail()).isEqualTo("Upstream endpoint 10 has open incident #55");
    }

    @Test
    void suppressionPointsAtTheRootEvenThroughASuppressedParent() {
        Incident parent = openIncident(55L);
        ReflectionTestUtils.setField(parent, "id", 60L);
        when(cascadingFailureService.findRootCause(7L, 42L)).thenReturn(Optional.of(parent));

        service.apply(List.of(decision(RuleDecision.Outcome.FIRING)));

        verify(incidentRepository).save(argThat(
                incident -> Long.valueOf(55L).equals(incident.getSuppressedByIncidentId()) && !incident.isAlerted()));
    }

    @Test
    void suppressedIncidentIsAnnouncedOnceItsUpstreamRecovers() {
        Incident suppressed = openIncident(55L);
        when(incidentRepository.findOpenByRuleId(3L)).thenReturn(Optional.of(suppressed));

        service.apply(List.of(decision(RuleDecision.Outcome.FIRING)));

        assertThat(suppressed.isSuppressed()).isFalse();
        assertThat(suppressed.isAlerted()).isTrue();
        assertThat(published).singleElement().isInstanceOf(IncidentLifecycleEvent.Fired.class);
        assertThat(timeline).extracting(IncidentEvent::getType).containsExactly(IncidentEvent.Type.UNSUPPRESSED);
    }

    @Test
    void clearResolvesAndAnnouncesWhenTheIncidentWasAlerted() {
        Incident open = openIncident(null);
        when(incidentRepository.findOpenByRuleId(3L)).thenReturn(Optional.of(open));

        service.apply(List.of(decision(RuleDecision.Outcome.CLEAR)));

        assertThat(open.getStatus()).isEqualTo(Incident.Status.RESOLVED);
        assertThat(open.getResolution()).isEqualTo(Incident.Resolution.RECOVERED);
        assertThat(published).singleElement().isInstanceOf(IncidentLifecycleEvent.Resolved.class);
    }

    @Test
    void suppressedIncidentResolvesQuietly() {
        Incident suppressed = openIncident(55L);
        when(incidentRepository.findOpenByRuleId(3L)).thenReturn(Optional.of(suppressed));

        service.apply(List.of(decision(RuleDecision.Outcome.CLEAR)));

        assertThat(suppressed.getStatus()).isEqualTo(Incident.Status.RESOLVED);
        assertThat(published).isEmpty();
    }

    @Test
    void pendingDoesNothing() {
        service.apply(List.of(decision(RuleDecision.Outcome.PENDING)));

        assertThat(published).isEmpty();
        verify(incidentRepository, never()).findOpenByRuleId(3L);
    }

    @Test
    void manualResolveRecordsTheUserAndRestartsTheBreachCount() {
        Incident open = openIncident(null);
        when(incidentRepository.findById(100L)).thenReturn(Optional.of(open));

        service.resolveManually(100L, CALLER);

        assertThat(open.getResolution()).isEqualTo(Incident.Resolution.MANUAL);
        assertThat(open.getResolvedByUserId()).isEqualTo(9L);
        assertThat(open.getResolvedAt()).isEqualTo(NOW.plusSeconds(600));
        verify(ruleStateRepository).reset(3L);
    }

    @Test
    void resolvingTwiceIsAConflict() {
        Incident resolved = openIncident(null);
        resolved.resolve(NOW, Incident.Resolution.RECOVERED, null);
        when(incidentRepository.findById(100L)).thenReturn(Optional.of(resolved));

        assertThatThrownBy(() -> service.resolveManually(100L, CALLER))
                .isInstanceOf(ApiException.class).hasMessageContaining("already resolved");
    }

    @Test
    void incidentsOfOtherWorkspacesAreNotFound() {
        Incident foreign = openIncident(null);
        ReflectionTestUtils.setField(foreign, "workspaceId", 8L);
        when(incidentRepository.findById(100L)).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> service.get(100L, CALLER)).isInstanceOf(ApiException.class).hasMessageContaining("not found");
    }

    @Test
    void recoveryStampedBeforeTheStartIsClampedToTheStart() {
        Incident open = openIncident(null);

        open.resolve(NOW.minusSeconds(5), Incident.Resolution.RECOVERED, null);

        assertThat(open.getResolvedAt()).isEqualTo(open.getStartedAt());
    }

    private RuleDecision decision(RuleDecision.Outcome outcome) {
        AlertSignal signal = AlertSignal.probe(42, 7, NOW, "UP", 200, 1540L);
        return new RuleDecision(rule, outcome, "Latency 1540ms exceeded 1000ms", 1, signal);
    }

    private Incident openIncident(Long suppressedBy) {
        Incident incident = Incident.open(rule, NOW, "Latency 1540ms exceeded 1000ms", suppressedBy);
        ReflectionTestUtils.setField(incident, "id", 100L);
        return incident;
    }
}
