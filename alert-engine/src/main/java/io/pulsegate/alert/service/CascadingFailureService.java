package io.pulsegate.alert.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.pulsegate.alert.dto.DependencyDtos;
import io.pulsegate.alert.model.Incident;
import io.pulsegate.alert.repository.DependencyGraphRepository;
import io.pulsegate.alert.repository.IncidentRepository;
import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.common.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * When a shared dependency fails, every endpoint behind it fails too, and
 * paging once per endpoint buries the one alert that matters. An incident
 * whose endpoint has an upstream endpoint with an open incident is recorded
 * as suppressed by it instead of being alerted.
 */
@Service
public class CascadingFailureService {

    private static final Logger log = LoggerFactory.getLogger(CascadingFailureService.class);

    /** Bounds the walk so a pathological graph costs a fixed number of Redis reads. */
    static final int MAX_DEPTH = 10;
    static final int MAX_ANCESTORS = 200;
    static final int MAX_DIRECT_DEPENDENCIES = 20;

    private final DependencyGraphRepository graphRepository;
    private final IncidentRepository incidentRepository;
    private final Counter graphUnavailable;

    public CascadingFailureService(
            DependencyGraphRepository graphRepository, IncidentRepository incidentRepository, MeterRegistry meterRegistry) {
        this.graphRepository = graphRepository;
        this.incidentRepository = incidentRepository;
        this.graphUnavailable = Counter.builder("pulsegate.alert.dependency_graph.unavailable")
                .description("Suppression checks skipped because the dependency graph could not be read")
                .register(meterRegistry);
    }

    /**
     * Fails open: if Redis cannot be read the incident is alerted normally.
     * A duplicate page during a Redis outage is the better failure than a
     * silent one.
     */
    public Optional<Incident> findRootCause(long workspaceId, long endpointId) {
        Set<Long> ancestors;
        try {
            ancestors = ancestors(workspaceId, endpointId);
        } catch (DataAccessException exception) {
            graphUnavailable.increment();
            log.warn("Dependency graph unavailable, not suppressing endpoint {}: {}", endpointId, exception.getMessage());
            return Optional.empty();
        }
        if (ancestors.isEmpty()) {
            return Optional.empty();
        }
        List<Incident> upstreamIncidents = incidentRepository.findOpenOnEndpoints(workspaceId, ancestors);
        return upstreamIncidents.stream().findFirst();
    }

    /** Every endpoint the given one depends on, directly or transitively; never includes itself. */
    Set<Long> ancestors(long workspaceId, long endpointId) {
        Set<Long> visited = new LinkedHashSet<>();
        Deque<Long> frontier = new ArrayDeque<>(List.of(endpointId));
        for (int depth = 0; depth < MAX_DEPTH && !frontier.isEmpty() && visited.size() < MAX_ANCESTORS; depth++) {
            Deque<Long> next = new ArrayDeque<>();
            for (Long current : frontier) {
                for (Long upstream : graphRepository.upstreamOf(workspaceId, current)) {
                    if (upstream != endpointId && visited.add(upstream)) {
                        next.add(upstream);
                    }
                }
            }
            frontier = next;
        }
        return visited;
    }

    public List<DependencyDtos.Dependencies> graph(long workspaceId, CallerIdentity caller) {
        caller.requireWorkspace(workspaceId);
        Map<Long, Set<Long>> graph = graphRepository.graph(workspaceId);
        return graph.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new DependencyDtos.Dependencies(entry.getKey(), new TreeSet<>(entry.getValue())))
                .toList();
    }

    /**
     * A cycle would make two endpoints suppress each other, so whichever
     * failed second would never alert even after the first recovered.
     */
    public DependencyDtos.Dependencies replace(long workspaceId, long endpointId, Set<Long> dependsOn, CallerIdentity caller) {
        caller.requireWorkspace(workspaceId);
        if (dependsOn.size() > MAX_DIRECT_DEPENDENCIES) {
            throw ApiException.badRequest("An endpoint may depend on at most " + MAX_DIRECT_DEPENDENCIES + " others");
        }
        if (dependsOn.contains(endpointId)) {
            throw ApiException.badRequest("An endpoint cannot depend on itself");
        }
        for (Long upstream : dependsOn) {
            if (ancestors(workspaceId, upstream).contains(endpointId)) {
                throw ApiException.badRequest(
                        "Endpoint " + upstream + " already depends on " + endpointId + "; the dependency would form a cycle");
            }
        }
        graphRepository.replace(workspaceId, endpointId, dependsOn);
        log.info("Endpoint {} in workspace {} now depends on {}", endpointId, workspaceId, dependsOn);
        return new DependencyDtos.Dependencies(endpointId, new TreeSet<>(dependsOn));
    }
}
