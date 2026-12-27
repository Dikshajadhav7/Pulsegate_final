package io.pulsegate.probe.service;

import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import javax.net.ssl.SSLException;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.probe.client.BlockedTargetException;
import io.pulsegate.probe.client.ProbeRequest;
import io.pulsegate.probe.client.ProbeResponse;
import io.pulsegate.probe.client.ResilientProbeExecutor;
import io.pulsegate.probe.config.ProbeProperties;
import io.pulsegate.probe.kafka.ProbeResultEvent;
import io.pulsegate.probe.kafka.ProbeResultProducer;
import io.pulsegate.probe.model.Endpoint;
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
    private final EndpointService endpointService;
    private final ResilientProbeExecutor probeExecutor;
    private final ProbeResultProducer resultProducer;
    private final ProbeProperties properties;
    private final MeterRegistry meterRegistry;
    private final Clock clock;

    public ProbeService(
            EndpointRepository endpointRepository,
            EndpointService endpointService,
            ResilientProbeExecutor probeExecutor,
            ProbeResultProducer resultProducer,
            ProbeProperties properties,
            MeterRegistry meterRegistry,
            Clock clock) {
        this.endpointRepository = endpointRepository;
        this.endpointService = endpointService;
        this.probeExecutor = probeExecutor;
        this.resultProducer = resultProducer;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
        this.clock = clock;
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
        ProbeOutcome outcome = probe(endpoint.getId(), new ProbeRequest(endpoint.getUrl(), endpoint.getMethod(), endpoint.getHeaders()),
                endpoint.getExpectedStatus());
        recordMetrics(outcome);
        publish(endpoint, outcome);
        return outcome;
    }

    public ProbeOutcome probe(long endpointId, ProbeRequest request, int expectedStatus) {
        Instant startedAt = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        try {
            ProbeResponse response = probeExecutor.execute(endpointId, request);
            return new ProbeOutcome(
                    startedAt,
                    ProbeClassifier.classify(response.statusCode(), expectedStatus, response.latencyMs(), properties.degradedLatencyMs()),
                    response.statusCode(),
                    response.latencyMs(),
                    response.responseSize(),
                    response.body(),
                    null);
        } catch (CallNotPermittedException exception) {
            return ProbeOutcome.failed(startedAt, "CIRCUIT_OPEN", null);
        } catch (HttpTimeoutException exception) {
            return ProbeOutcome.failed(startedAt, "TIMEOUT", properties.requestTimeout().toMillis());
        } catch (BlockedTargetException exception) {
            log.info("Blocked probe of endpoint {}: {}", endpointId, exception.getMessage());
            return ProbeOutcome.failed(startedAt, "TARGET_BLOCKED", null);
        } catch (SSLException exception) {
            return ProbeOutcome.failed(startedAt, "TLS_ERROR", null);
        } catch (IOException exception) {
            return ProbeOutcome.failed(startedAt, "CONNECTION_FAILED", null);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return ProbeOutcome.failed(startedAt, "INTERRUPTED", null);
        } catch (Exception exception) {
            log.warn("Unexpected probe failure for endpoint {}", endpointId, exception);
            return ProbeOutcome.failed(startedAt, "PROBE_ERROR", null);
        }
    }

    private void publish(Endpoint endpoint, ProbeOutcome outcome) {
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
