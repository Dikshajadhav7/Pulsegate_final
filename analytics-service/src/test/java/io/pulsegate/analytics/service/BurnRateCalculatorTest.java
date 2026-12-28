package io.pulsegate.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.pulsegate.analytics.service.BurnRateCalculator.Evaluation;
import io.pulsegate.analytics.service.BurnRateCalculator.WindowCounts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BurnRateCalculatorTest {

    private static final double BUDGET_99_9 = 0.1;
    private static final int THIRTY_DAYS = 720;

    @ParameterizedTest(name = "{0}h period -> threshold {1}")
    @CsvSource({
            "720,  14.4",
            "168,  3.36",
            "2160, 43.2",
            "24,   1.0",
            "1,    1.0"
    })
    void scalesTheThresholdWithThePolicyPeriod(int periodHours, double expected) {
        assertThat(BurnRateCalculator.threshold(periodHours)).isCloseTo(expected, within(1e-9));
    }

    @Test
    void reportsBurnRateAsErrorRateOverAllowedRate() {
        // 6 failures in 300 checks is a 2% error rate against a 0.1% allowance.
        Evaluation evaluation = BurnRateCalculator.evaluate(BUDGET_99_9, THIRTY_DAYS,
                new WindowCounts(5, 0, 300, 6, 1000, 6));

        assertThat(evaluation.longBurnRate()).isCloseTo(20.0, within(1e-9));
        assertThat(evaluation.shortBurnRate()).isEqualTo(0.0);
    }

    @Test
    void breachesOnlyWhenBothWindowsBurnPastTheThreshold() {
        WindowCounts sustained = new WindowCounts(5, 1, 60, 2, 1000, 2);
        WindowCounts recovered = new WindowCounts(5, 0, 60, 2, 1000, 2);
        WindowCounts blip = new WindowCounts(5, 1, 60, 0, 1000, 1);

        assertThat(BurnRateCalculator.evaluate(BUDGET_99_9, THIRTY_DAYS, sustained).thresholdExceeded()).isTrue();
        assertThat(BurnRateCalculator.evaluate(BUDGET_99_9, THIRTY_DAYS, recovered).thresholdExceeded()).isFalse();
        assertThat(BurnRateCalculator.evaluate(BUDGET_99_9, THIRTY_DAYS, blip).thresholdExceeded()).isFalse();
    }

    @Test
    void ignoresWindowsWithTooFewChecksToMeanAnything() {
        Evaluation evaluation = BurnRateCalculator.evaluate(BUDGET_99_9, THIRTY_DAYS, new WindowCounts(1, 1, 3, 3, 3, 3));

        assertThat(evaluation.longBurnRate()).isEqualTo(1000.0);
        assertThat(evaluation.thresholdExceeded()).isFalse();
    }

    @Test
    void hasNoBurnRateWithoutAnyData() {
        Evaluation evaluation = BurnRateCalculator.evaluate(BUDGET_99_9, THIRTY_DAYS, new WindowCounts(0, 0, 0, 0, 0, 0));

        assertThat(evaluation.longBurnRate()).isNull();
        assertThat(evaluation.remainingBudgetPercent()).isNull();
        assertThat(evaluation.thresholdExceeded()).isFalse();
    }

    @Test
    void tracksRemainingBudgetAndGoesNegativeOnceOverspent() {
        // A 1% budget over 10,000 checks allows 100 failures.
        assertThat(BurnRateCalculator.evaluate(1.0, THIRTY_DAYS, new WindowCounts(5, 0, 60, 0, 10_000, 25))
                .remainingBudgetPercent()).isCloseTo(75.0, within(1e-9));
        assertThat(BurnRateCalculator.evaluate(1.0, THIRTY_DAYS, new WindowCounts(5, 0, 60, 0, 10_000, 150))
                .remainingBudgetPercent()).isCloseTo(-50.0, within(1e-9));
    }
}
