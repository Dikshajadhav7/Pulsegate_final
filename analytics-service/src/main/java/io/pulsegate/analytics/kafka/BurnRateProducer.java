package io.pulsegate.analytics.kafka;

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
 * A dropped burn-rate event is self-healing: the next computation a minute
 * later re-evaluates the policy and publishes again while the breach lasts.
 */
@Component
public class BurnRateProducer {

    private static final Logger log = LoggerFactory.getLogger(BurnRateProducer.class);
    private static final long SEND_TIMEOUT_MS = 5000;

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final Counter droppedEvents;

    public BurnRateProducer(KafkaTemplate<String, Object> kafkaTemplate, MeterRegistry meterRegistry) {
        this.kafkaTemplate = kafkaTemplate;
        this.droppedEvents = Counter.builder("pulsegate.analytics.burnrate.dropped")
                .description("Burn-rate events that could not be published after retries")
                .register(meterRegistry);
    }

    /** Fallback on the outer retry aspect for the reason given on the probe engine's producer. */
    @Retry(name = "kafka-producer", fallbackMethod = "drop")
    @CircuitBreaker(name = "kafka-producer")
    public void publish(BurnRateEvent event) throws InterruptedException, ExecutionException, TimeoutException {
        kafkaTemplate.send(Topics.SLA_BURN_RATE, Long.toString(event.endpointId()), event)
                .get(SEND_TIMEOUT_MS, TimeUnit.MILLISECONDS);
    }

    @SuppressWarnings("unused")
    private void drop(BurnRateEvent event, Throwable failure) {
        droppedEvents.increment();
        log.error("Dropped burn-rate event for policy {}: {}", event.policyId(), failure.toString());
    }
}
