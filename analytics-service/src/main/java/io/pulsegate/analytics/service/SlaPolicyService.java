package io.pulsegate.analytics.service;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import io.pulsegate.analytics.dto.SlaDtos;
import io.pulsegate.analytics.model.SlaPolicy;
import io.pulsegate.analytics.repository.ProbeResultRepository;
import io.pulsegate.analytics.repository.SlaPolicyRepository;
import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.common.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SlaPolicyService {

    private static final Logger log = LoggerFactory.getLogger(SlaPolicyService.class);

    private final SlaPolicyRepository policyRepository;
    private final ProbeResultRepository probeResultRepository;
    private final Clock clock;

    public SlaPolicyService(SlaPolicyRepository policyRepository, ProbeResultRepository probeResultRepository, Clock clock) {
        this.policyRepository = policyRepository;
        this.probeResultRepository = probeResultRepository;
        this.clock = clock;
    }

    /**
     * Analytics holds no endpoint registry, so ownership is checked against
     * the workspace recorded on the endpoint's results. A policy for an
     * endpoint that has not reported yet is accepted: its burn rate only ever
     * counts results carrying the policy's own workspace.
     */
    @Transactional
    public SlaDtos.PolicyCreated create(SlaDtos.CreatePolicyRequest request, CallerIdentity caller) {
        caller.requireWorkspace(request.workspaceId());
        Optional<Long> resultWorkspace = probeResultRepository.findWorkspaceId(request.endpointId());
        if (resultWorkspace.isPresent() && !resultWorkspace.get().equals(request.workspaceId())) {
            throw ApiException.badRequest("Endpoint " + request.endpointId() + " does not belong to workspace " + request.workspaceId());
        }
        SlaPolicy policy = policyRepository.save(new SlaPolicy(
                request.workspaceId(), request.endpointId(), request.errorBudgetPercent(), request.periodHours(), clock.instant()));
        log.info("Created SLA policy {} for endpoint {} ({}% over {}h)",
                policy.getId(), policy.getEndpointId(), policy.getErrorBudgetPercent(), policy.getPeriodHours());
        return new SlaDtos.PolicyCreated(policy.getId());
    }

    public List<SlaDtos.Policy> list(long workspaceId, CallerIdentity caller) {
        caller.requireWorkspace(workspaceId);
        return policyRepository.findByWorkspaceIdOrderByIdAsc(workspaceId).stream()
                .map(SlaPolicyService::toDto)
                .toList();
    }

    @Transactional
    public void delete(long policyId, CallerIdentity caller) {
        policyRepository.delete(requireVisible(policyId, caller));
    }

    /** Policies in other workspaces answer 404, so their ids cannot be probed. */
    public SlaPolicy requireVisible(long policyId, CallerIdentity caller) {
        return policyRepository.findById(policyId)
                .filter(policy -> caller.workspaceIds().contains(policy.getWorkspaceId()))
                .orElseThrow(() -> ApiException.notFound("SLA policy", policyId));
    }

    static SlaDtos.Policy toDto(SlaPolicy policy) {
        return new SlaDtos.Policy(policy.getId(), policy.getWorkspaceId(), policy.getEndpointId(),
                policy.getErrorBudgetPercent(), policy.getPeriodHours(), policy.getCreatedAt());
    }
}
