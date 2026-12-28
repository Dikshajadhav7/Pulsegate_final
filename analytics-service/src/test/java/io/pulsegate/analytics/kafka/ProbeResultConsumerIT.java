package io.pulsegate.analytics.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;

import io.pulsegate.analytics.dto.AnalyticsDtos;
import io.pulsegate.analytics.service.AnalyticsService;
import io.pulsegate.common.security.CallerIdentity;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/**
 * Runs against real Kafka and PostgreSQL because the behaviour under test
 * lives in their semantics: redelivery, ON CONFLICT, percentile_cont and
 * date_bin. Skipped, not failed, on machines without Docker.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.kafka.consumer.auto-offset-reset=earliest"
})
@Testcontainers(disabledWithoutDocker = true)
class ProbeResultConsumerIT {

    // probe-engine owns these topics in a real deployment, so this service
    // does not declare them itself.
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
    }

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

    private static final CallerIdentity CALLER =
            new CallerIdentity(CallerIdentity.AuthType.USER, 1L, "ops@example.com", null, Set.of(1L));

    @Autowired
    private KafkaProperties kafkaProperties;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AnalyticsService analyticsService;

    private KafkaTemplate<String, String> kafkaTemplate;

    /** Raw strings, so malformed payloads can be sent as-is. */
    @BeforeEach
    void createRawTemplate() {
        Map<String, Object> producerProperties = kafkaProperties.buildProducerProperties();
        producerProperties.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        kafkaTemplate = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(
                producerProperties, new StringSerializer(), new StringSerializer()));
    }

    @AfterEach
    void closeRawTemplate() {
        kafkaTemplate.destroy();
    }

    @Test
    void storesEachProbeResultOnceEvenWhenRedelivered() {
        Instant timestamp = Instant.now().truncatedTo(ChronoUnit.MILLIS).minusSeconds(60);
        String payload = """
                {"endpointId":123,"workspaceId":1,"timestamp":"%s","status":"UP","httpCode":200,"latencyMs":142,"responseSize":1024}
                """.formatted(timestamp);

        kafkaTemplate.send(Topics.PROBE_RESULTS, "123", payload);
        kafkaTemplate.send(Topics.PROBE_RESULTS, "123", payload);
        kafkaTemplate.send(Topics.PROBE_RESULTS, "123", """
                {"endpointId":123,"workspaceId":1,"timestamp":"%s","status":"DOWN","httpCode":503,"latencyMs":40,"responseSize":0}
                """.formatted(timestamp.plusSeconds(30)));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                jdbcTemplate.queryForObject("SELECT count(*) FROM probe_results WHERE endpoint_id = 123", Long.class))
                .isEqualTo(2L));

        AnalyticsDtos.Trends trends = analyticsService.trends(123L, "24h", CALLER);
        assertThat(trends.totalChecks()).isEqualTo(2);
        assertThat(trends.uptimePercent()).isEqualTo(50.0);
        assertThat(trends.avgLatency()).isEqualTo(91.0);
    }

    @Test
    void skipsMalformedPayloadsWithoutBlockingThePartition() {
        Instant timestamp = Instant.now().truncatedTo(ChronoUnit.MILLIS).minusSeconds(120);
        kafkaTemplate.send(Topics.PROBE_RESULTS, "456", "{not json");
        kafkaTemplate.send(Topics.PROBE_RESULTS, "456", """
                {"endpointId":456,"workspaceId":1,"timestamp":"%s","status":"UP","httpCode":200,"latencyMs":10,"responseSize":5}
                """.formatted(timestamp));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                jdbcTemplate.queryForObject("SELECT count(*) FROM probe_results WHERE endpoint_id = 456", Long.class))
                .isEqualTo(1L));
    }
}
