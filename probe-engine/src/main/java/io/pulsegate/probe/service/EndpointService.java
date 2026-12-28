package io.pulsegate.probe.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.common.web.ApiException;
import io.pulsegate.probe.client.ResilientProbeExecutor;
import io.pulsegate.probe.dto.EndpointDtos;
import io.pulsegate.probe.model.Endpoint;
import io.pulsegate.probe.model.ProbeJob;
import io.pulsegate.probe.repository.EndpointRepository;
import io.pulsegate.probe.repository.ProbeJobRepository;
import io.pulsegate.probe.scheduler.ProbeSchedule;
import io.pulsegate.probe.scheduler.ProbeScheduler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EndpointService {

    private static final String DEFAULT_METHOD = "GET";
    private static final int DEFAULT_FREQUENCY_MINUTES = 5;
    private static final int DEFAULT_EXPECTED_STATUS = 200;

    private final EndpointRepository endpointRepository;
    private final ProbeJobRepository probeJobRepository;
    private final ProbeScheduler probeScheduler;
    private final ResilientProbeExecutor probeExecutor;
    private final Clock clock;

    public EndpointService(
            EndpointRepository endpointRepository,
            ProbeJobRepository probeJobRepository,
            ProbeScheduler probeScheduler,
            ResilientProbeExecutor probeExecutor,
            Clock clock) {
        this.endpointRepository = endpointRepository;
        this.probeJobRepository = probeJobRepository;
        this.probeScheduler = probeScheduler;
        this.probeExecutor = probeExecutor;
        this.clock = clock;
    }

    @Transactional
    public long create(EndpointDtos.CreateRequest request, CallerIdentity caller) {
        caller.requireWorkspace(request.workspaceId());
        Endpoint.EndpointSpec spec = toSpec(request.name(), request.url(), request.method(), request.frequencyMinutes(),
                request.headers(), request.expectedStatus(), request.extractor());
        Endpoint endpoint = endpointRepository.save(new Endpoint(request.workspaceId(), spec, clock.instant()));
        probeScheduler.schedule(endpoint);
        return endpoint.getId();
    }

    @Transactional(readOnly = true)
    public List<EndpointDtos.Response> list(long workspaceId, CallerIdentity caller) {
        caller.requireWorkspace(workspaceId);
        return endpointRepository.findByWorkspaceIdOrderByNameAsc(workspaceId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public EndpointDtos.Response get(long endpointId, CallerIdentity caller) {
        return toResponse(requireAccessible(endpointId, caller));
    }

    @Transactional
    public EndpointDtos.Response update(long endpointId, EndpointDtos.UpdateRequest request, CallerIdentity caller) {
        Endpoint endpoint = requireAccessible(endpointId, caller);
        int previousFrequency = endpoint.getFrequencyMinutes();
        endpoint.apply(toSpec(request.name(), request.url(), request.method(), request.frequencyMinutes(),
                request.headers(), request.expectedStatus(), request.extractor()));
        if (endpoint.getFrequencyMinutes() != previousFrequency) {
            probeScheduler.schedule(endpoint);
        }
        return toResponse(endpoint);
    }

    @Transactional
    public void delete(long endpointId, CallerIdentity caller) {
        Endpoint endpoint = requireAccessible(endpointId, caller);
        probeScheduler.unschedule(endpointId);
        endpointRepository.delete(endpoint);
        probeExecutor.forget(endpointId);
    }

    @Transactional(readOnly = true)
    public Endpoint requireAccessible(long endpointId, CallerIdentity caller) {
        Endpoint endpoint = endpointRepository.findById(endpointId)
                .orElseThrow(() -> ApiException.notFound("Endpoint", endpointId));
        // Report endpoints in foreign workspaces as missing so ids cannot be
        // used to probe which endpoints exist in other tenants.
        if (!caller.workspaceIds().contains(endpoint.getWorkspaceId())) {
            throw ApiException.notFound("Endpoint", endpointId);
        }
        return endpoint;
    }

    private static Endpoint.EndpointSpec toSpec(
            String name, String url, String method, Integer frequencyMinutes,
            Map<String, String> headers, Integer expectedStatus, String extractor) {
        int frequency = Objects.requireNonNullElse(frequencyMinutes, DEFAULT_FREQUENCY_MINUTES);
        if (!ProbeSchedule.isAllowed(frequency)) {
            throw ApiException.badRequest("frequencyMinutes must be one of " + ProbeSchedule.ALLOWED_FREQUENCIES);
        }
        ChainService.validateExtractor(extractor);
        return new Endpoint.EndpointSpec(
                name.trim(),
                url.trim(),
                Objects.requireNonNullElse(method, DEFAULT_METHOD),
                frequency,
                headers == null || headers.isEmpty() ? null : headers,
                Objects.requireNonNullElse(expectedStatus, DEFAULT_EXPECTED_STATUS),
                extractor == null || extractor.isBlank() ? null : extractor.trim());
    }

    private EndpointDtos.Response toResponse(Endpoint endpoint) {
        return new EndpointDtos.Response(
                endpoint.getId(),
                endpoint.getWorkspaceId(),
                endpoint.getName(),
                endpoint.getUrl(),
                endpoint.getMethod(),
                endpoint.getFrequencyMinutes(),
                endpoint.getHeaders(),
                endpoint.getExpectedStatus(),
                endpoint.getExtractor(),
                endpoint.getCreatedAt(),
                probeJobRepository.findByEndpointId(endpoint.getId()).map(ProbeJob::getNextRun).orElse(null));
    }
}
