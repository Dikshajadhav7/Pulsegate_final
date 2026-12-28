package io.pulsegate.alert.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.pulsegate.alert.model.Incident;
import io.pulsegate.alert.repository.DependencyGraphRepository;
import io.pulsegate.alert.repository.IncidentRepository;
import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.common.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;

class CascadingFailureServiceTest {

    private static final long WORKSPACE = 7L;
    private static final CallerIdentity CALLER =
            new CallerIdentity(CallerIdentity.AuthType.USER, 1L, "ops@example.com", null, Set.of(WORKSPACE));

    private final DependencyGraphRepository graphRepository = mock(DependencyGraphRepository.class);
    private final IncidentRepository incidentRepository = mock(IncidentRepository.class);
    private final Map<Long, Set<Long>> graph = new HashMap<>();
    private CascadingFailureService service;

    @BeforeEach
    void setUp() {
        service = new CascadingFailureService(graphRepository, incidentRepository, new SimpleMeterRegistry());
        when(graphRepository.upstreamOf(eq(WORKSPACE), anyLong()))
                .thenAnswer(invocation -> graph.getOrDefault(invocation.<Long>getArgument(1), Set.of()));
    }

    @Test
    void ancestorsAreTransitive() {
        // checkout -> payments -> database, checkout -> auth
        graph.put(3L, Set.of(2L, 4L));
        graph.put(2L, Set.of(1L));

        assertThat(service.ancestors(WORKSPACE, 3L)).containsExactlyInAnyOrder(1L, 2L, 4L);
        assertThat(service.ancestors(WORKSPACE, 1L)).isEmpty();
    }

    @Test
    void ancestorWalkTerminatesOnACycleAlreadyInTheGraph() {
        graph.put(1L, Set.of(2L));
        graph.put(2L, Set.of(1L));

        assertThat(service.ancestors(WORKSPACE, 1L)).containsExactly(2L);
    }

    @Test
    void ancestorWalkStopsAtTheDepthLimit() {
        for (long node = 1; node <= 30; node++) {
            graph.put(node, Set.of(node + 1));
        }

        assertThat(service.ancestors(WORKSPACE, 1L)).hasSize(CascadingFailureService.MAX_DEPTH);
    }

    @Test
    void rootCauseIsTheOldestOpenIncidentUpstream() {
        graph.put(3L, Set.of(2L));
        graph.put(2L, Set.of(1L));
        Incident root = mock(Incident.class);
        when(incidentRepository.findOpenOnEndpoints(eq(WORKSPACE), anyCollection())).thenReturn(List.of(root));

        assertThat(service.findRootCause(WORKSPACE, 3L)).containsSame(root);
        verify(incidentRepository).findOpenOnEndpoints(WORKSPACE, Set.of(2L, 1L));
    }

    @Test
    void endpointWithoutDependenciesSkipsTheIncidentQuery() {
        assertThat(service.findRootCause(WORKSPACE, 3L)).isEmpty();
        verify(incidentRepository, never()).findOpenOnEndpoints(anyLong(), anyCollection());
    }

    @Test
    void unreadableGraphFailsOpen() {
        when(graphRepository.upstreamOf(eq(WORKSPACE), anyLong())).thenThrow(new RedisConnectionFailureException("refused"));

        assertThat(service.findRootCause(WORKSPACE, 3L)).isEmpty();
    }

    @Test
    void rejectsADependencyThatWouldCloseACycle() {
        graph.put(2L, Set.of(1L));

        assertThatThrownBy(() -> service.replace(WORKSPACE, 1L, Set.of(2L), CALLER))
                .isInstanceOf(ApiException.class).hasMessageContaining("cycle");
        verify(graphRepository, never()).replace(anyLong(), anyLong(), anyCollection());
    }

    @Test
    void rejectsSelfDependency() {
        assertThatThrownBy(() -> service.replace(WORKSPACE, 1L, Set.of(1L), CALLER))
                .isInstanceOf(ApiException.class).hasMessageContaining("itself");
    }

    @Test
    void acceptsADiamond() {
        graph.put(2L, Set.of(1L));
        graph.put(3L, Set.of(1L));

        assertThat(service.replace(WORKSPACE, 4L, Set.of(2L, 3L), CALLER).dependsOn()).containsExactly(2L, 3L);
        verify(graphRepository).replace(WORKSPACE, 4L, Set.of(2L, 3L));
    }

    @Test
    void foreignWorkspaceIsForbidden() {
        assertThatThrownBy(() -> service.replace(8L, 4L, Set.of(2L), CALLER)).isInstanceOf(ApiException.class);
    }
}
