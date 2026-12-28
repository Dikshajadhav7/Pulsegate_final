package io.pulsegate.alert.kafka;

import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.pulsegate.alert.model.AlertSignal;
import io.pulsegate.alert.service.AlertEvaluationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Payloads arrive as strings and are parsed here, so a malformed record
 * surfaces as a JsonProcessingException that the error handler skips without
 * retrying. Idempotency lives in rule evaluation, which ignores any event not
 * newer than the last one applied to a rule.
 */
@Component
public class AlertEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(AlertEventConsumer.class);

    private final ObjectMapper objectMapper;
    private final AlertEvaluationService evaluationService;
    private final MeterRegistry meterRegistry;

    public AlertEventConsumer(ObjectMapper objectMapper, AlertEvaluationService evaluationService, MeterRegistry meterRegistry) {
        this.objectMapper = objectMapper;
        this.evaluationService = evaluationService;
        this.meterRegistry = meterRegistry;
    }

    @KafkaListener(topics = Topics.PROBE_RESULTS, groupId = "${spring.application.name}")
    public void onProbeResult(String payload) throws JsonProcessingException {
        InboundMessages.ProbeResult message = objectMapper.readValue(payload, InboundMessages.ProbeResult.class);
        if (!message.isComplete()) {
            discard(Topics.PROBE_RESULTS, payload);
            return;
        }
        handle(Topics.PROBE_RESULTS, message.toSignal());
    }

    @KafkaListener(topics = Topics.CHAIN_RESULTS, groupId = "${spring.application.name}")
    public void onChainResult(String payload) throws JsonProcessingException {
        InboundMessages.ChainResult message = objectMapper.readValue(payload, InboundMessages.ChainResult.class);
        if (!message.isComplete()) {
            discard(Topics.CHAIN_RESULTS, payload);
            return;
        }
        handle(Topics.CHAIN_RESULTS, message.toSignal());
    }

    @KafkaListener(topics = Topics.SLA_BURN_RATE, groupId = "${spring.application.name}")
    public void onBurnRate(String payload) throws JsonProcessingException {
        InboundMessages.BurnRate message = objectMapper.readValue(payload, InboundMessages.BurnRate.class);
        if (!message.isComplete()) {
            discard(Topics.SLA_BURN_RATE, payload);
            return;
        }
        handle(Topics.SLA_BURN_RATE, message.toSignal());
    }

    private void handle(String topic, AlertSignal signal) {
        List<AlertEvaluationService.RuleDecision> decisions = evaluationService.evaluate(signal);
        for (AlertEvaluationService.RuleDecision decision : decisions) {
            if (decision.outcome() == AlertEvaluationService.RuleDecision.Outcome.FIRING) {
                log.info("Rule {} firing on endpoint {}: {}", decision.rule().getId(), signal.endpointId(), decision.reason());
            }
        }
        meterRegistry.counter("pulsegate.alert.events", "topic", topic, "outcome", "evaluated").increment();
    }

    private void discard(String topic, String payload) {
        log.warn("Discarding incomplete {} record: {}", topic, payload);
        meterRegistry.counter("pulsegate.alert.events", "topic", topic, "outcome", "invalid").increment();
    }
}
