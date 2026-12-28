package io.pulsegate.probe.service;

import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import javax.net.ssl.SSLException;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.pulsegate.probe.client.BlockedTargetException;
import io.pulsegate.probe.client.ProbeRequest;
import io.pulsegate.probe.client.ProbeResponse;
import io.pulsegate.probe.client.ResilientProbeExecutor;
import io.pulsegate.probe.config.ProbeProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Executes one HTTP check and turns every way it can end, response or
 * failure, into a ProbeOutcome. Shared by endpoint probes and chain steps so
 * both report failures with the same vocabulary.
 */
@Component
public class TargetProber {

    private static final Logger log = LoggerFactory.getLogger(TargetProber.class);

    private final ResilientProbeExecutor probeExecutor;
    private final ProbeProperties properties;
    private final Clock clock;

    public TargetProber(ResilientProbeExecutor probeExecutor, ProbeProperties properties, Clock clock) {
        this.probeExecutor = probeExecutor;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * @param targetKey names the circuit breaker; each endpoint and each
     *                  chain step gets its own so one bad hop cannot open
     *                  the breaker for a healthy one
     */
    public ProbeOutcome probe(String targetKey, ProbeRequest request, int expectedStatus) {
        Instant startedAt = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        try {
            ProbeResponse response = probeExecutor.execute(targetKey, request);
            return new ProbeOutcome(
                    startedAt,
                    ProbeClassifier.classify(response.statusCode(), expectedStatus, response.latencyMs(), properties.degradedLatencyMs()),
                    response.statusCode(),
                    response.latencyMs(),
                    response.responseSize(),
                    response.body(),
                    response.headers(),
                    null);
        } catch (CallNotPermittedException exception) {
            return ProbeOutcome.failed(startedAt, "CIRCUIT_OPEN", null);
        } catch (HttpTimeoutException exception) {
            return ProbeOutcome.failed(startedAt, "TIMEOUT", properties.requestTimeout().toMillis());
        } catch (BlockedTargetException exception) {
            log.info("Blocked probe of {}: {}", targetKey, exception.getMessage());
            return ProbeOutcome.failed(startedAt, "TARGET_BLOCKED", null);
        } catch (SSLException exception) {
            return ProbeOutcome.failed(startedAt, "TLS_ERROR", null);
        } catch (IOException exception) {
            return ProbeOutcome.failed(startedAt, "CONNECTION_FAILED", null);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return ProbeOutcome.failed(startedAt, "INTERRUPTED", null);
        } catch (IllegalArgumentException exception) {
            // URI.create on a rendered chain URL that is no longer valid.
            return ProbeOutcome.failed(startedAt, "INVALID_URL", null);
        } catch (Exception exception) {
            log.warn("Unexpected probe failure for {}", targetKey, exception);
            return ProbeOutcome.failed(startedAt, "PROBE_ERROR", null);
        }
    }
}
