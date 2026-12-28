package io.pulsegate.probe.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.pulsegate.probe.client.ProbeRequest;
import io.pulsegate.probe.client.ResilientProbeExecutor;
import io.pulsegate.probe.kafka.ChainResultEvent;
import io.pulsegate.probe.model.ChainStep;
import io.pulsegate.probe.model.Endpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Runs an endpoint's dependent steps after its own probe. Variables flow
 * forward only: the root endpoint's extractor feeds step 1, step 1's feeds
 * step 2, and so on, with later values overriding earlier ones of the same
 * name. The chain stops at the first failing step, since every later step
 * depends on it and probing them would only report noise.
 */
@Service
public class ChainProbeService {

    private static final Logger log = LoggerFactory.getLogger(ChainProbeService.class);
    static final String PASS = "PASS";
    static final String FAIL = "FAIL";

    private final TargetProber targetProber;
    private final Clock clock;

    public ChainProbeService(TargetProber targetProber, Clock clock) {
        this.targetProber = targetProber;
        this.clock = clock;
    }

    public ChainResultEvent run(Endpoint endpoint, ProbeOutcome rootOutcome, List<ChainStep> steps) {
        List<ChainResultEvent.Step> results = new ArrayList<>();
        boolean passed = rootOutcome.succeeded();
        Map<String, String> variables = new HashMap<>();

        if (passed) {
            variables.putAll(extract(endpoint.getExtractor(), rootOutcome));
            for (ChainStep step : steps) {
                ProbeOutcome stepOutcome = runStep(endpoint, step, variables);
                results.add(new ChainResultEvent.Step(
                        step.getStepOrder(), step.getUrl(), stepOutcome.httpCode(), stepOutcome.latencyMs()));
                if (!stepOutcome.succeeded()) {
                    passed = false;
                    log.debug("Chain for endpoint {} failed at step {}: {}", endpoint.getId(), step.getStepOrder(),
                            stepOutcome.failureReason() != null ? stepOutcome.failureReason() : stepOutcome.httpCode());
                    break;
                }
                variables.putAll(extract(step.getExtractor(), stepOutcome));
            }
        }

        return new ChainResultEvent(
                endpoint.getId(),
                endpoint.getId(),
                endpoint.getWorkspaceId(),
                rootOutcome.timestamp(),
                passed ? PASS : FAIL,
                List.copyOf(results));
    }

    private ProbeOutcome runStep(Endpoint endpoint, ChainStep step, Map<String, String> variables) {
        ProbeRequest request;
        try {
            Map<String, String> headers = new LinkedHashMap<>();
            step.getHeaders().forEach((name, value) -> headers.put(name, TemplateRenderer.render(value, variables)));
            request = new ProbeRequest(TemplateRenderer.render(step.getUrl(), variables), step.getMethod(), headers);
        } catch (TemplateRenderer.UnresolvedVariableException exception) {
            return ProbeOutcome.failed(clock.instant(), "UNRESOLVED_VARIABLE", null);
        }
        return targetProber.probe(
                ResilientProbeExecutor.chainStepKey(endpoint.getId(), step.getStepOrder()), request, step.getExpectedStatus());
    }

    private static Map<String, String> extract(String extractor, ProbeOutcome outcome) {
        if (extractor == null) {
            return Map.of();
        }
        // Extractors were validated on save; a definition that fails to parse
        // now means the code and stored data disagree, which is worth a log.
        try {
            return ExtractionRules.parse(extractor).extract(outcome.body(), outcome.headers());
        } catch (IllegalArgumentException exception) {
            log.warn("Ignoring invalid stored extractor: {}", exception.getMessage());
            return Map.of();
        }
    }
}
