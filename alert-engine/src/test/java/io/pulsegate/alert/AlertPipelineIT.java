package io.pulsegate.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.pulsegate.alert.kafka.Topics;
import io.pulsegate.alert.model.AlertCondition;
import io.pulsegate.alert.model.AlertRule;
import io.pulsegate.alert.model.Incident;
import io.pulsegate.alert.model.Severity;
import io.pulsegate.alert.repository.AlertRuleRepository;
import io.pulsegate.alert.repository.IncidentRepository;
import io.pulsegate.alert.service.CascadingFailureService;
import io.pulsegate.common.security.CallerIdentity;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/**
 * The whole path from probe result to announced incident, on the real
 * brokers, because what matters here is how the pieces interact: breach
 * counting across redeliveries, suppression read from Redis, and the
 * after-commit announcement on alert.fired.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.kafka.consumer.auto-offset-reset=earliest"
})
@Testcontainers(disabledWithoutDocker = true)
class AlertPipelineIT {

    // The inbound topics belong to probe-engine and analytics-service.
    @TestConfiguration
    static class InboundTopics {

        @Bean
        NewTopic probeResultsTopic() {
            return new NewTopic(Topics.PROBE_RESULTS, 1, (short) 1);
        }

        @Bean
        NewTopic chainResultsTopic() {
            return new NewTopic(Topics.CHAIN_RESULTS, 1, (short) 1);
        }

        @Bean
        NewTopic burnRateTopic() {
            return new NewTopic(Topics.SLA_BURN_RATE, 1, (short) 1);
        }
    }

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

    @Container
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    private static final long WORKSPACE = 1L;
    private static final long DATABASE = 10L;
    private static final long CHECKOUT = 42L;
    private static final CallerIdentity CALLER =
            new CallerIdentity(CallerIdentity.AuthType.USER, 1L, "ops@example.com", null, Set.of(WORKSPACE));

    @Autowired
    private KafkaProperties kafkaProperties;

    @Autowired
    private AlertRuleRepository ruleRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private CascadingFailureService cascadingFailureService;

    private KafkaTemplate<String, String> producer;
    private KafkaConsumer<String, String> firedConsumer;

    @BeforeEach
    void setUp() {
        Map<String, Object> producerProperties = kafkaProperties.buildProducerProperties();
        producerProperties.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        producer = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(
                producerProperties, new StringSerializer(), new StringSerializer()));
        Map<String, Object> consumerProperties = kafkaProperties.buildConsumerProperties();
        consumerProperties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        consumerProperties.put(ConsumerConfig.GROUP_ID_CONFIG, "alert-pipeline-it");
        consumerProperties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        firedConsumer = new KafkaConsumer<>(consumerProperties, new StringDeserializer(), new StringDeserializer());
        firedConsumer.subscribe(List.of(Topics.ALERT_FIRED));
    }

    @AfterEach
    void tearDown() {
        producer.destroy();
        firedConsumer.close();
    }

    @Test
    void alertsOnTheRootCauseAndHoldsBackItsDependents() {
        long databaseRule = rule(DATABASE, 1);
        long checkoutRule = rule(CHECKOUT, 2);
        cascadingFailureService.replace(WORKSPACE, CHECKOUT, Set.of(DATABASE), CALLER);
        Instant start = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(600);

        probe(DATABASE, start, "DOWN");
        Incident root = awaitOpenIncident(databaseRule);
        assertThat(root.isSuppressed()).isFalse();

        probe(CHECKOUT, start, "DOWN");
        probe(CHECKOUT, start.plusSeconds(60), "DOWN");
        probe(CHECKOUT, start.plusSeconds(60), "DOWN");
        Incident dependent = awaitOpenIncident(checkoutRule);
        assertThat(dependent.getSuppressedByIncidentId()).isEqualTo(root.getId());

        List<String> fired = drainFired(Duration.ofSeconds(5));
        assertThat(fired).hasSize(1).allSatisfy(payload -> assertThat(payload).contains("\"incidentId\":" + root.getId()));

        probe(DATABASE, start.plusSeconds(120), "UP");
        await().atMost(Duration.ofSeconds(30)).until(() -> incidentRepository.findOpenByRuleId(databaseRule).isEmpty());

        probe(CHECKOUT, start.plusSeconds(120), "DOWN");
        await().atMost(Duration.ofSeconds(30)).until(() ->
                incidentRepository.findById(dependent.getId()).map(incident -> !incident.isSuppressed()).orElse(false));
        assertThat(drainFired(Duration.ofSeconds(5)))
                .singleElement().satisfies(payload -> assertThat(payload).contains("\"incidentId\":" + dependent.getId()));
    }

    private long rule(long endpointId, int consecutiveChecks) {
        return ruleRepository.save(new AlertRule(WORKSPACE,
                new AlertRule.RuleSpec(endpointId, AlertCondition.DOWN, 0, consecutiveChecks, Severity.HIGH, true),
                Instant.now())).getId();
    }

    private void probe(long endpointId, Instant timestamp, String status) {
        producer.send(Topics.PROBE_RESULTS, Long.toString(endpointId), """
                {"endpointId":%d,"workspaceId":%d,"timestamp":"%s","status":"%s","httpCode":503,"latencyMs":30,"responseSize":0}
                """.formatted(endpointId, WORKSPACE, timestamp, status));
    }

    private Incident awaitOpenIncident(long ruleId) {
        await().atMost(Duration.ofSeconds(30)).until(() -> incidentRepository.findOpenByRuleId(ruleId).isPresent());
        return incidentRepository.findOpenByRuleId(ruleId).orElseThrow();
    }

    private List<String> drainFired(Duration window) {
        List<String> payloads = new ArrayList<>();
        Instant deadline = Instant.now().plus(window);
        while (Instant.now().isBefore(deadline)) {
            for (ConsumerRecord<String, String> record : firedConsumer.poll(Duration.ofMillis(500))) {
                payloads.add(record.value());
            }
        }
        return payloads;
    }
}
