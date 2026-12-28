package io.pulsegate.analytics.service;

import java.time.Duration;

/**
 * Multi-window burn-rate evaluation, following the approach in the Google
 * SRE workbook's alerting chapter.
 *
 * <p>Burn rate is the observed error rate divided by the rate the budget
 * allows: 1.0 spends the budget exactly over the period, 14.4 spends a 30
 * day budget in about two days. A policy is in breach when the long window
 * burns fast enough to consume {@value #ALERT_BUDGET_FRACTION} of the whole
 * budget within that window, and the short window confirms it is still
 * happening. The short window is what lets an alert clear within minutes of
 * recovery instead of an hour.
 */
public final class BurnRateCalculator {

    /** Share of the total budget whose consumption within the long window triggers a breach. */
    static final double ALERT_BUDGET_FRACTION = 0.02;
    public static final Duration LONG_WINDOW = Duration.ofHours(1);
    public static final Duration SHORT_WINDOW = Duration.ofMinutes(5);

    /**
     * Below this many checks a single failure swings the error rate to an
     * extreme, so the window is treated as having no signal.
     */
    static final long MIN_CHECKS = 5;

    private BurnRateCalculator() {
    }

    public static Evaluation evaluate(double errorBudgetPercent, int periodHours, WindowCounts counts) {
        double allowedErrorRate = errorBudgetPercent / 100.0;
        double threshold = threshold(periodHours);

        Double longBurn = burnRate(counts.longTotal(), counts.longFailures(), allowedErrorRate);
        Double shortBurn = burnRate(counts.shortTotal(), counts.shortFailures(), allowedErrorRate);
        boolean exceeded = longBurn != null && shortBurn != null
                && counts.longTotal() >= MIN_CHECKS
                && longBurn >= threshold
                && shortBurn >= threshold;

        Double remainingBudgetPercent = null;
        if (counts.periodTotal() > 0) {
            double consumed = ((double) counts.periodFailures() / counts.periodTotal()) / allowedErrorRate;
            remainingBudgetPercent = (1.0 - consumed) * 100.0;
        }
        return new Evaluation(longBurn, shortBurn, threshold, exceeded, remainingBudgetPercent);
    }

    /**
     * Scales the burn rate at which the long window consumes
     * ALERT_BUDGET_FRACTION of the budget: 14.4 for a 30 day period. Never
     * below 1.0, because for very short periods the formula would flag rates
     * that do not even exhaust the budget.
     */
    static double threshold(int periodHours) {
        double longWindowHours = Math.min(LONG_WINDOW.toMinutes() / 60.0, periodHours);
        return Math.max(1.0, ALERT_BUDGET_FRACTION * periodHours / longWindowHours);
    }

    static Double burnRate(long total, long failures, double allowedErrorRate) {
        if (total == 0) {
            return null;
        }
        return ((double) failures / total) / allowedErrorRate;
    }

    public record WindowCounts(
            long shortTotal,
            long shortFailures,
            long longTotal,
            long longFailures,
            long periodTotal,
            long periodFailures) {
    }

    /**
     * @param longBurnRate           burn rate over the long window; this is the
     *                               figure reported as the policy's current burn rate
     * @param remainingBudgetPercent share of the period's budget not yet spent;
     *                               negative once the objective has been missed
     */
    public record Evaluation(
            Double longBurnRate,
            Double shortBurnRate,
            double threshold,
            boolean thresholdExceeded,
            Double remainingBudgetPercent) {
    }
}
