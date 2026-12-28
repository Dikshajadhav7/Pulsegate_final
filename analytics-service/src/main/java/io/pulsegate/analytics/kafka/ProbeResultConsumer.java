package io.pulsegate.analytics.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.pulsegate.analytics.repository.ChainResultRepository;
import io.pulsegate.analytics.repository.ProbeResultRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Idempotent by construction: each result is keyed by (endpoint_id,
 * timestamp), so a redelivered record hits ON CONFLICT DO NOTHING instead of
 * double-counting a check in uptime and SLA figures.
 *
 * <p>Payloads arrive as strings and are parsed here, so a malformed record
 * surfaces as a JsonProcessingException that the error handler skips without
 * retrying, rather than as a deserializer failure that blocks the partition.
 */
@Component
public class ProbeResultConsumer {

    private static final Logger log = LoggerFactory.getLogger(ProbeResultConsumer.class);

    private final ObjectMapper objectMapper;
    private final ProbeResultRepository probeResultRepository;
    private final ChainResultRepository chainResultRepository;
    private final MeterRegistry meterRegistry;

    public ProbeResultConsumer(
            ObjectMapper objectMapper,
            ProbeResultRepository probeResultRepository,
            ChainResultRepository chainResultRepository,
            MeterRegistry meterRegistry) {
        this.objectMapper = objectMapper;
        this.probeResultRepository = probeResultRepository;
        this.chainResultRepository = chainResultRepository;
        this.meterRegistry = meterRegistry;
    }

    @KafkaListener(topics = Topics.PROBE_RESULTS, groupId = "${spring.application.name}")
    public void onProbeResult(String payload) throws JsonProcessingException {
        ProbeResultMessage message = objectMapper.readValue(payload, ProbeResultMessage.class);
        if (!message.isComplete()) {
            log.warn("Discarding incomplete probe result: {}", payload);
            meterRegistry.counter("pulsegate.analytics.events", "topic", Topics.PROBE_RESULTS, "outcome", "invalid").increment();
            return;
        }
        boolean stored = probeResultRepository.insert(message);
        meterRegistry.counter("pulsegate.analytics.events", "topic", Topics.PROBE_RESULTS,
                "outcome", stored ? "stored" : "duplicate").increment();
    }

    @KafkaListener(topics = Topics.CHAIN_RESULTS, groupId = "${spring.application.name}")
    public void onChainResult(String payload) throws JsonProcessingException {
        ChainResultMessage message = objectMapper.readValue(payload, ChainResultMessage.class);
        if (!message.isComplete()) {
            log.warn("Discarding incomplete chain result: {}", payload);
            meterRegistry.counter("pulsegate.analytics.events", "topic", Topics.CHAIN_RESULTS, "outcome", "invalid").increment();
            return;
        }
        boolean stored = chainResultRepository.insert(message);
        meterRegistry.counter("pulsegate.analytics.events", "topic", Topics.CHAIN_RESULTS,
                "outcome", stored ? "stored" : "duplicate").increment();
    }
}
