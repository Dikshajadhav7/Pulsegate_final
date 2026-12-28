package io.pulsegate.probe.service;

import java.time.Duration;
import java.util.List;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.probe.client.ProbeRequest;
import io.pulsegate.probe.client.ResilientProbeExecutor;
import io.pulsegate.probe.kafka.ChainResultEvent;
import io.pulsegate.probe.kafka.ProbeResultEvent;
import io.pulsegate.probe.kafka.ProbeResultProducer;
import io.pulsegate.probe.model.ChainStep;
import io.pulsegate.probe.model.Endpoint;
import io.pulsegate.probe.repository.ChainStepRepository;
import io.pulsegate.probe.repository.EndpointRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Deliberately not transactional: holding a database connection for the
 * duration of an outbound HTTP call to a slow target would let a handful of
 * unhealthy endpoints exhaust the pool.
 */
@Service
public class ProbeService {

    private static final Logger log = LoggerFactory.getLogger(ProbeService.class);

    private final EndpointRepository endpointRepository;
    private final ChainStepRepository chainStepRepository;
    private final EndpointService endpointService;
    private final TargetProber targetProber;
    private final ChainProbeService chainProbeService;
    private final ProbeResultProducer resultProducer;
    private final MeterRegistry meterRegistry;

    public ProbeService(
            EndpointRepository endpointRepository,
            ChainStepRepository chainStepRepository,
            EndpointService endpointService,
            TargetProber targetProber,
            ChainProbeService chainProbeService,
            ProbeResultProducer resultProducer,
            MeterRegistry meterRegistry) {
        this.endpointRepository = endpointRepository;
        this.chainStepRepository = chainStepRepository;
        this.endpointService = endpointService;
        this.targetProber = targetProber;
        this.chainProbeService = chainProbeService;
        this.resultProducer = resultProducer;
        this.meterRegistry = meterRegistry;
    }

    public void runScheduled(long endpointId) {
        endpointRepository.findById(endpointId).ifPresentOrElse(
                this::probeAndPublish,
                // Deletion and an in-flight trigger can race; the job is gone
                // on the next firing, so there is nothing to recover here.
                () -> log.debug("Skipping probe for deleted endpoint {}", endpointId));
    }

    public ProbeOutcome runManual(long endpointId, CallerIdentity caller) {
        return probeAndPublish(endpointService.requireAccessible(endpointId, caller));
    }

    ProbeOutcome probeAndPublish(Endpoint endpoint) {
        ProbeOutcome outcome = targetProber.probe(
                ResilientProbeExecutor.endpointKey(endpoint.getId()),
                new ProbeRequest(endpoint.getUrl(), endpoint.getMethod(), endpoint.getHeaders()),
                endpoint.getExpectedStatus());
        recordMetrics(outcome);
        publishProbeResult(endpoint, outcome);

        List<ChainStep> steps = chainStepRepository.findByEndpointIdOrderByStepOrderAsc(endpoint.getId());
        if (!steps.isEmpty()) {
            ChainResultEvent chainResult = chainProbeService.run(endpoint, outcome, steps);
            meterRegistry.counter("pulsegate.chain.executions", "status", chainResult.overallStatus()).increment();
            publishChainResult(chainResult);
        }
        return outcome;
    }

    private void publishProbeResult(Endpoint endpoint, ProbeOutcome outcome) {
        ProbeResultEvent event = new ProbeResultEvent(
                endpoint.getId(),
                endpoint.getWorkspaceId(),
                outcome.timestamp(),
                outcome.status().name(),
                outcome.httpCode(),
                outcome.latencyMs(),
                outcome.responseSize());
        try {
            resultProducer.publishProbeResult(event);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            // The producer's fallback already counted and logged the drop.
            log.debug("Probe result for endpoint {} not published", endpoint.getId(), exception);
        }
    }

    private void publishChainResult(ChainResultEvent event) {
        try {
            resultProducer.publishChainResult(event);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            log.debug("Chain result for endpoint {} not published", event.endpointId(), exception);
        }
    }

    private void recordMetrics(ProbeOutcome outcome) {
        meterRegistry.counter("pulsegate.probe.executions", "status", outcome.status().name()).increment();
        if (outcome.latencyMs() != null && outcome.httpCode() != null) {
            Timer.builder("pulsegate.probe.latency")
                    .publishPercentileHistogram()
                    .register(meterRegistry)
                    .record(Duration.ofMillis(outcome.latencyMs()));
        }
    }
}
