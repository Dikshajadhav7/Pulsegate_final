package io.pulsegate.alert.kafka;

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
 * Records are keyed by incident id so a fired and its resolved land on the
 * same partition and are seen in order. The incident row is already
 * committed when these run; a send that still fails after retries is
 * dropped and counted, and the incident itself remains correct.
 *
 * <p>The fallback sits on the retry, the outermost aspect, so the breaker
 * records every attempt and the drop happens only once retries are spent or
 * the breaker is open.
 */
@Component
public class AlertEventProducer {

    private static final Logger log = LoggerFactory.getLogger(AlertEventProducer.class);
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(5);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final Counter droppedEvents;

    public AlertEventProducer(KafkaTemplate<String, Object> kafkaTemplate, MeterRegistry meterRegistry) {
        this.kafkaTemplate = kafkaTemplate;
        this.droppedEvents = Counter.builder("pulsegate.alert.events.dropped")
                .description("Alert lifecycle events that could not be published after retries")
                .register(meterRegistry);
    }

    @Retry(name = "kafka-producer", fallbackMethod = "dropFired")
    @CircuitBreaker(name = "kafka-producer")
    public void publishFired(OutboundEvents.AlertFired event) throws InterruptedException, ExecutionException, TimeoutException {
        send(Topics.ALERT_FIRED, event.incidentId(), event);
    }

    @Retry(name = "kafka-producer", fallbackMethod = "dropResolved")
    @CircuitBreaker(name = "kafka-producer")
    public void publishResolved(OutboundEvents.AlertResolved event) throws InterruptedException, ExecutionException, TimeoutException {
        send(Topics.ALERT_RESOLVED, event.incidentId(), event);
    }

    @Retry(name = "kafka-producer", fallbackMethod = "dropDeliveryFailure")
    @CircuitBreaker(name = "kafka-producer")
    public void publishDeliveryFailure(OutboundEvents.NotificationDeliveryFailed event)
            throws InterruptedException, ExecutionException, TimeoutException {
        send(Topics.NOTIFICATION_DELIVERY_FAILED, event.incidentId(), event);
    }

    protected void send(String topic, long incidentId, Object payload) throws InterruptedException, ExecutionException, TimeoutException {
        kafkaTemplate.send(topic, Long.toString(incidentId), payload).get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
    }

    @SuppressWarnings("unused")
    private void dropFired(OutboundEvents.AlertFired event, Throwable failure) {
        drop(Topics.ALERT_FIRED, event.incidentId(), failure);
    }

    @SuppressWarnings("unused")
    private void dropResolved(OutboundEvents.AlertResolved event, Throwable failure) {
        drop(Topics.ALERT_RESOLVED, event.incidentId(), failure);
    }

    @SuppressWarnings("unused")
    private void dropDeliveryFailure(OutboundEvents.NotificationDeliveryFailed event, Throwable failure) {
        drop(Topics.NOTIFICATION_DELIVERY_FAILED, event.incidentId(), failure);
    }

    private void drop(String topic, long incidentId, Throwable failure) {
        droppedEvents.increment();
        log.error("Dropped {} event for incident {}: {}", topic, incidentId, failure.toString());
    }
}
