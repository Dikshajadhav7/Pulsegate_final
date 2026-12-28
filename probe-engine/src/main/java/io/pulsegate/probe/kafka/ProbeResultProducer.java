package io.pulsegate.probe.kafka;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Sends are awaited rather than fire-and-forget so the retry and breaker see
 * broker failures; Quartz worker threads can afford the wait. Records are
 * keyed by endpoint id, which keeps each endpoint's results ordered within
 * one partition for consumers.
 *
 * <p>Delivery is at-least-once with a bounded retry; a result that still
 * cannot be sent is dropped and counted. A transactional outbox would close
 * that gap at the cost of a write per probe.
 *
 * <p>The fallback sits on the retry, the outermost aspect, so the breaker
 * records every attempt and the drop happens only once retries are spent or
 * the breaker is open. On the breaker it would swallow the first failure and
 * the retry would never run.
 */
@Component
public class ProbeResultProducer {

    private static final Logger log = LoggerFactory.getLogger(ProbeResultProducer.class);
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(5);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final Counter droppedEvents;

    public ProbeResultProducer(KafkaTemplate<String, Object> kafkaTemplate, MeterRegistry meterRegistry) {
        this.kafkaTemplate = kafkaTemplate;
        this.droppedEvents = Counter.builder("pulsegate.probe.events.dropped")
                .description("Probe events that could not be published after retries")
                .register(meterRegistry);
    }

    @Retry(name = "kafka-producer", fallbackMethod = "dropProbeResult")
    @CircuitBreaker(name = "kafka-producer")
    public void publishProbeResult(ProbeResultEvent event) throws InterruptedException, ExecutionException, TimeoutException {
        send(Topics.PROBE_RESULTS, event.endpointId(), event);
    }

    @Retry(name = "kafka-producer", fallbackMethod = "dropChainResult")
    @CircuitBreaker(name = "kafka-producer")
    public void publishChainResult(ChainResultEvent event) throws InterruptedException, ExecutionException, TimeoutException {
        send(Topics.CHAIN_RESULTS, event.endpointId(), event);
    }

    protected void send(String topic, long endpointId, Object payload)
            throws InterruptedException, ExecutionException, TimeoutException {
        kafkaTemplate.send(topic, Long.toString(endpointId), payload).get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
    }

    @SuppressWarnings("unused")
    private void dropProbeResult(ProbeResultEvent event, Throwable failure) {
        droppedEvents.increment();
        log.error("Dropped probe result for endpoint {} at {}: {}", event.endpointId(), event.timestamp(), failure.toString());
    }

    @SuppressWarnings("unused")
    private void dropChainResult(ChainResultEvent event, Throwable failure) {
        droppedEvents.increment();
        log.error("Dropped chain result for endpoint {} at {}: {}", event.endpointId(), event.timestamp(), failure.toString());
    }
}
