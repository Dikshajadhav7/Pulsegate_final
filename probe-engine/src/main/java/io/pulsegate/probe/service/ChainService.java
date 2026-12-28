package io.pulsegate.probe.service;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.common.web.ApiException;
import io.pulsegate.probe.dto.ChainDtos;
import io.pulsegate.probe.model.ChainStep;
import io.pulsegate.probe.model.Endpoint;
import io.pulsegate.probe.repository.ChainStepRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChainService {

    private static final int MAX_STEPS = 20;

    private final ChainStepRepository chainStepRepository;
    private final EndpointService endpointService;

    public ChainService(ChainStepRepository chainStepRepository, EndpointService endpointService) {
        this.chainStepRepository = chainStepRepository;
        this.endpointService = endpointService;
    }

    /**
     * Replaces the whole chain. Steps are edited as an ordered unit in the
     * UI, and replacing avoids the reordering conflicts that per-step updates
     * against the unique (endpoint_id, step_order) constraint would cause.
     * An empty list removes the chain.
     */
    @Transactional
    public List<ChainDtos.StepResponse> replace(long endpointId, List<ChainDtos.StepRequest> requests, CallerIdentity caller) {
        Endpoint endpoint = endpointService.requireAccessible(endpointId, caller);
        validate(requests);

        chainStepRepository.deleteByEndpointId(endpoint.getId());
        List<ChainStep> steps = requests.stream()
                .sorted(Comparator.comparing(ChainDtos.StepRequest::stepOrder))
                .map(request -> new ChainStep(
                        endpoint.getId(),
                        request.stepOrder(),
                        request.url().trim(),
                        Objects.requireNonNullElse(request.method(), "GET"),
                        blankToNull(request.extractor()),
                        request.headers(),
                        Objects.requireNonNullElse(request.expectedStatus(), 200)))
                .toList();
        return chainStepRepository.saveAll(steps).stream().map(ChainService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<ChainDtos.StepResponse> get(long endpointId, CallerIdentity caller) {
        Endpoint endpoint = endpointService.requireAccessible(endpointId, caller);
        return chainStepRepository.findByEndpointIdOrderByStepOrderAsc(endpoint.getId()).stream()
                .map(ChainService::toResponse)
                .toList();
    }

    private static void validate(List<ChainDtos.StepRequest> requests) {
        if (requests.size() > MAX_STEPS) {
            throw ApiException.badRequest("A chain may have at most " + MAX_STEPS + " steps");
        }
        Set<Integer> seenOrders = new HashSet<>();
        for (ChainDtos.StepRequest request : requests) {
            if (!seenOrders.add(request.stepOrder())) {
                throw ApiException.badRequest("Duplicate stepOrder " + request.stepOrder());
            }
            validateExtractor(request.extractor());
        }
    }

    static void validateExtractor(String extractor) {
        try {
            ExtractionRules.parse(extractor);
        } catch (IllegalArgumentException exception) {
            throw ApiException.badRequest("Invalid extractor: " + exception.getMessage());
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static ChainDtos.StepResponse toResponse(ChainStep step) {
        return new ChainDtos.StepResponse(
                step.getId(),
                step.getStepOrder(),
                step.getUrl(),
                step.getMethod(),
                step.getExtractor(),
                step.getHeaders(),
                step.getExpectedStatus());
    }
}
