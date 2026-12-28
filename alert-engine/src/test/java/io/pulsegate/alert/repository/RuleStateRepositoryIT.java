package io.pulsegate.alert.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.OptionalInt;

import io.pulsegate.alert.model.AlertCondition;
import io.pulsegate.alert.model.AlertRule;
import io.pulsegate.alert.model.Severity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Against real PostgreSQL because the guarantee under test is the upsert's
 * conflict-path WHERE clause, which no in-memory substitute reproduces.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=false"
})
@Testcontainers(disabledWithoutDocker = true)
class RuleStateRepositoryIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final Instant T0 = Instant.parse("2026-03-01T12:00:00Z");

    @Autowired
    private RuleStateRepository ruleStateRepository;

    @Autowired
    private AlertRuleRepository ruleRepository;

    private long ruleId;

    @BeforeEach
    void createRule() {
        ruleId = ruleRepository.save(new AlertRule(1L,
                new AlertRule.RuleSpec(10L, AlertCondition.DOWN, 0, 3, Severity.HIGH, true), T0)).getId();
    }

    @Test
    void countsConsecutiveBreachesAndResetsOnRecovery() {
        assertThat(ruleStateRepository.record(ruleId, true, T0)).hasValue(1);
        assertThat(ruleStateRepository.record(ruleId, true, T0.plusSeconds(60))).hasValue(2);
        assertThat(ruleStateRepository.record(ruleId, false, T0.plusSeconds(120))).hasValue(0);
        assertThat(ruleStateRepository.record(ruleId, true, T0.plusSeconds(180))).hasValue(1);
    }

    @Test
    void redeliveredAndOutOfOrderEventsChangeNothing() {
        ruleStateRepository.record(ruleId, true, T0);
        ruleStateRepository.record(ruleId, true, T0.plusSeconds(60));

        assertThat(ruleStateRepository.record(ruleId, true, T0.plusSeconds(60))).isEqualTo(OptionalInt.empty());
        assertThat(ruleStateRepository.record(ruleId, false, T0)).isEqualTo(OptionalInt.empty());
        assertThat(ruleStateRepository.record(ruleId, true, T0.plusSeconds(120))).hasValue(3);
    }

    @Test
    void resetStartsTheCountAfresh() {
        ruleStateRepository.record(ruleId, true, T0);
        ruleStateRepository.reset(ruleId);

        assertThat(ruleStateRepository.record(ruleId, true, T0)).hasValue(1);
    }
}
