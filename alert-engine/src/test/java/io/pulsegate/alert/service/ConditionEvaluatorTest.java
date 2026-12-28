package io.pulsegate.alert.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;

import io.pulsegate.alert.model.AlertCondition;
import io.pulsegate.alert.model.AlertSignal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ConditionEvaluatorTest {

    private static final Instant NOW = Instant.parse("2026-03-01T12:00:00Z");

    @ParameterizedTest
    @CsvSource({
            "500, true",
            "503, true",
            "599, true",
            "499, false",
            "200, false",
    })
    void http500MatchesTheWholeServerErrorClass(int httpCode, boolean breached) {
        assertThat(verdict(AlertCondition.HTTP_500, 0, probe("DOWN", httpCode, 40L)).breached()).isEqualTo(breached);
    }

    @Test
    void http500IgnoresProbesThatGotNoResponse() {
        assertThat(verdict(AlertCondition.HTTP_500, 0, probe("DOWN", null, null)).breached()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "404, true",
            "400, true",
            "500, false",
            "302, false",
    })
    void http4xxMatchesClientErrors(int httpCode, boolean breached) {
        assertThat(verdict(AlertCondition.HTTP_4XX, 0, probe("DOWN", httpCode, 40L)).breached()).isEqualTo(breached);
    }

    @ParameterizedTest
    @CsvSource({
            "1001, true",
            "1000, false",
            "120, false",
    })
    void latencyIsStrictlyGreaterThanThreshold(long latencyMs, boolean breached) {
        assertThat(verdict(AlertCondition.LATENCY, 1000, probe("UP", 200, latencyMs)).breached()).isEqualTo(breached);
    }

    @Test
    void latencyDoesNotTreatAFailedProbeAsFast() {
        ConditionEvaluator.Verdict verdict = verdict(AlertCondition.LATENCY, 1000, probe("DOWN", null, null));

        assertThat(verdict.breached()).isFalse();
    }

    @Test
    void latencyReasonNamesObservedValueAndThreshold() {
        assertThat(verdict(AlertCondition.LATENCY, 1000, probe("DEGRADED", 200, 1540L)).reason())
                .isEqualTo("Latency 1540ms exceeded 1000ms");
    }

    @Test
    void downCoversTimeoutsWithoutAResponse() {
        ConditionEvaluator.Verdict verdict = verdict(AlertCondition.DOWN, 0, probe("DOWN", null, null));

        assertThat(verdict.breached()).isTrue();
        assertThat(verdict.reason()).isEqualTo("Endpoint is down (no response)");
    }

    @Test
    void degradedIsNotDown() {
        assertThat(verdict(AlertCondition.DOWN, 0, probe("DEGRADED", 200, 2400L)).breached()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "DOWN, true",
            "DEGRADED, true",
            "UP, false",
    })
    void chainFailureIsAnythingButUp(String overallStatus, boolean breached) {
        AlertSignal signal = AlertSignal.chain(1, 1, NOW, overallStatus);

        assertThat(verdict(AlertCondition.CHAIN_FAILURE, 0, signal).breached()).isEqualTo(breached);
    }

    @Test
    void burnRateWithZeroThresholdDefersToThePolicyVerdict() {
        assertThat(verdict(AlertCondition.BURN_RATE, 0, AlertSignal.burnRate(1, 1, NOW, 20.0, true)).breached()).isTrue();
        assertThat(verdict(AlertCondition.BURN_RATE, 0, AlertSignal.burnRate(1, 1, NOW, 20.0, false)).breached()).isFalse();
    }

    @Test
    void burnRateWithThresholdComparesTheRateItself() {
        assertThat(verdict(AlertCondition.BURN_RATE, 6, AlertSignal.burnRate(1, 1, NOW, 6.0, false)).breached()).isTrue();
        assertThat(verdict(AlertCondition.BURN_RATE, 6, AlertSignal.burnRate(1, 1, NOW, 5.9, true)).breached()).isFalse();
        assertThat(verdict(AlertCondition.BURN_RATE, 6, AlertSignal.burnRate(1, 1, NOW, null, false)).breached()).isFalse();
    }

    @Test
    void burnRateReasonIsLocaleIndependent() {
        assertThat(verdict(AlertCondition.BURN_RATE, 0, AlertSignal.burnRate(1, 1, NOW, 14.44, true)).reason())
                .isEqualTo("Error budget burning at 14.4x the sustainable rate");
    }

    @Test
    void signalsFromOtherSourcesAreNotApplicable() {
        AlertSignal chain = AlertSignal.chain(1, 1, NOW, "DOWN");
        AlertSignal burn = AlertSignal.burnRate(1, 1, NOW, 50.0, true);

        assertThat(ConditionEvaluator.evaluate(AlertCondition.DOWN, 0, chain)).isEmpty();
        assertThat(ConditionEvaluator.evaluate(AlertCondition.LATENCY, 1000, burn)).isEmpty();
        assertThat(ConditionEvaluator.evaluate(AlertCondition.CHAIN_FAILURE, 0, probe("DOWN", 500, 10L))).isEmpty();
        assertThat(ConditionEvaluator.evaluate(AlertCondition.BURN_RATE, 0, chain)).isEmpty();
    }

    private static AlertSignal probe(String status, Integer httpCode, Long latencyMs) {
        return AlertSignal.probe(1, 1, NOW, status, httpCode, latencyMs);
    }

    private static ConditionEvaluator.Verdict verdict(AlertCondition condition, int threshold, AlertSignal signal) {
        Optional<ConditionEvaluator.Verdict> verdict = ConditionEvaluator.evaluate(condition, threshold, signal);
        assertThat(verdict).isPresent();
        return verdict.get();
    }
}
