package io.pulsegate.alert.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.OptionalInt;

import io.pulsegate.alert.model.AlertCondition;
import io.pulsegate.alert.model.AlertRule;
import io.pulsegate.alert.model.AlertSignal;
import io.pulsegate.alert.model.Severity;
import io.pulsegate.alert.repository.AlertRuleRepository;
import io.pulsegate.alert.repository.RuleStateRepository;
import io.pulsegate.alert.service.AlertEvaluationService.RuleDecision.Outcome;
import io.pulsegate.common.web.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AlertEvaluationServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-01T12:00:00Z");

    private final AlertRuleRepository ruleRepository = mock(AlertRuleRepository.class);
    private final RuleStateRepository ruleStateRepository = mock(RuleStateRepository.class);
    private final AlertEvaluationService service = new AlertEvaluationService(ruleRepository, ruleStateRepository);

    @Test
    void firesOnceConsecutiveBreachesReachTheRequiredCount() {
        AlertRule rule = rule(1L, AlertCondition.DOWN, 0, 3);
        givenRules(rule);
        when(ruleStateRepository.record(1L, true, NOW)).thenReturn(OptionalInt.of(3));

        List<AlertEvaluationService.RuleDecision> decisions = service.evaluate(probe("DOWN", 503, 20L));

        assertThat(decisions).singleElement().satisfies(decision -> {
            assertThat(decision.outcome()).isEqualTo(Outcome.FIRING);
            assertThat(decision.consecutiveBreaches()).isEqualTo(3);
            assertThat(decision.reason()).isEqualTo("Endpoint is down (HTTP 503)");
        });
    }

    @Test
    void staysPendingBelowTheRequiredCount() {
        givenRules(rule(1L, AlertCondition.DOWN, 0, 3));
        when(ruleStateRepository.record(1L, true, NOW)).thenReturn(OptionalInt.of(2));

        assertThat(service.evaluate(probe("DOWN", 503, 20L))).singleElement()
                .extracting(AlertEvaluationService.RuleDecision::outcome).isEqualTo(Outcome.PENDING);
    }

    @Test
    void clearsOnAHealthyCheck() {
        givenRules(rule(1L, AlertCondition.LATENCY, 1000, 1));
        when(ruleStateRepository.record(1L, false, NOW)).thenReturn(OptionalInt.of(0));

        assertThat(service.evaluate(probe("UP", 200, 150L))).singleElement()
                .extracting(AlertEvaluationService.RuleDecision::outcome).isEqualTo(Outcome.CLEAR);
    }

    @Test
    void staleRedeliveryProducesNoDecision() {
        givenRules(rule(1L, AlertCondition.DOWN, 0, 1));
        when(ruleStateRepository.record(1L, true, NOW)).thenReturn(OptionalInt.empty());

        assertThat(service.evaluate(probe("DOWN", 503, 20L))).isEmpty();
    }

    @Test
    void rulesOnOtherSourcesAreNotTouched() {
        givenRules(rule(1L, AlertCondition.CHAIN_FAILURE, 0, 1), rule(2L, AlertCondition.HTTP_500, 0, 1));
        when(ruleStateRepository.record(2L, true, NOW)).thenReturn(OptionalInt.of(1));

        List<AlertEvaluationService.RuleDecision> decisions = service.evaluate(probe("DOWN", 500, 20L));

        assertThat(decisions).extracting(decision -> decision.rule().getId()).containsExactly(2L);
        verify(ruleStateRepository, never()).record(eq(1L), anyBoolean(), eq(NOW));
    }

    @Test
    void looksUpRulesByEndpointAndWorkspaceTogether() {
        service.evaluate(AlertSignal.probe(42, 7, NOW, "DOWN", null, null));

        verify(ruleRepository).findByEndpointIdAndWorkspaceIdAndActiveTrue(42L, 7L);
    }

    @Test
    void thresholdIsRequiredForLatencyAndRejectedWhereUnused() {
        assertThat(AlertRuleService.validatedThreshold(AlertCondition.LATENCY, 1000)).isEqualTo(1000);
        assertThat(AlertRuleService.validatedThreshold(AlertCondition.DOWN, null)).isZero();
        assertThat(AlertRuleService.validatedThreshold(AlertCondition.BURN_RATE, 6)).isEqualTo(6);
        assertThatThrownBy(() -> AlertRuleService.validatedThreshold(AlertCondition.LATENCY, null))
                .isInstanceOf(ApiException.class).hasMessageContaining("requires a positive threshold");
        assertThatThrownBy(() -> AlertRuleService.validatedThreshold(AlertCondition.HTTP_500, 500))
                .isInstanceOf(ApiException.class).hasMessageContaining("does not take a threshold");
    }

    @Test
    void labelsReadLikeTheConditionsUsersWrite() {
        assertThat(AlertRule.conditionLabel(AlertCondition.LATENCY, 1000)).isEqualTo("LATENCY>1000");
        assertThat(AlertRule.conditionLabel(AlertCondition.HTTP_500, 0)).isEqualTo("HTTP_500");
        assertThat(AlertRule.conditionLabel(AlertCondition.BURN_RATE, 0)).isEqualTo("BURN_RATE");
        assertThat(AlertRule.conditionLabel(AlertCondition.BURN_RATE, 6)).isEqualTo("BURN_RATE>=6");
    }

    private void givenRules(AlertRule... rules) {
        when(ruleRepository.findByEndpointIdAndWorkspaceIdAndActiveTrue(anyLong(), anyLong())).thenReturn(List.of(rules));
    }

    private static AlertSignal probe(String status, Integer httpCode, Long latencyMs) {
        return AlertSignal.probe(42, 7, NOW, status, httpCode, latencyMs);
    }

    private static AlertRule rule(long id, AlertCondition condition, int threshold, int consecutiveChecks) {
        AlertRule rule = new AlertRule(7L, new AlertRule.RuleSpec(42L, condition, threshold, consecutiveChecks, Severity.HIGH, true), NOW);
        ReflectionTestUtils.setField(rule, "id", id);
        return rule;
    }
}
