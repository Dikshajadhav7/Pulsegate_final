package io.pulsegate.alert.service;

import java.util.Locale;
import java.util.Optional;

import io.pulsegate.alert.model.AlertCondition;
import io.pulsegate.alert.model.AlertSignal;

/**
 * Pure evaluation of one condition against one signal. Kept free of state
 * and I/O so the same code backs live evaluation and the rule test endpoint.
 */
public final class ConditionEvaluator {

    private ConditionEvaluator() {
    }

    /**
     * @return empty when the signal says nothing about the condition (wrong
     *         source); otherwise whether it breaches, with a human-readable reason
     */
    public static Optional<Verdict> evaluate(AlertCondition condition, int threshold, AlertSignal signal) {
        if (condition.source() != signal.source()) {
            return Optional.empty();
        }
        return Optional.of(switch (condition) {
            case DOWN -> "DOWN".equals(signal.status())
                    ? Verdict.breach("Endpoint is down" + describeHttp(signal))
                    : Verdict.ok();
            case HTTP_500 -> signal.httpCode() != null && signal.httpCode() >= 500 && signal.httpCode() <= 599
                    ? Verdict.breach("Server error HTTP " + signal.httpCode())
                    : Verdict.ok();
            case HTTP_4XX -> signal.httpCode() != null && signal.httpCode() >= 400 && signal.httpCode() <= 499
                    ? Verdict.breach("Client error HTTP " + signal.httpCode())
                    : Verdict.ok();
            case LATENCY -> signal.latencyMs() != null && signal.latencyMs() > threshold
                    ? Verdict.breach("Latency " + signal.latencyMs() + "ms exceeded " + threshold + "ms")
                    : Verdict.ok();
            case CHAIN_FAILURE -> signal.status() != null && !"UP".equals(signal.status())
                    ? Verdict.breach("Chain probe finished " + signal.status())
                    : Verdict.ok();
            case BURN_RATE -> evaluateBurnRate(threshold, signal);
        });
    }

    private static Verdict evaluateBurnRate(int threshold, AlertSignal signal) {
        boolean breached = threshold == 0
                ? Boolean.TRUE.equals(signal.burnThresholdExceeded())
                : signal.burnRate() != null && signal.burnRate() >= threshold;
        if (!breached) {
            return Verdict.ok();
        }
        String rate = signal.burnRate() == null ? "unknown" : String.format(Locale.ROOT, "%.1fx", signal.burnRate());
        return Verdict.breach("Error budget burning at " + rate + " the sustainable rate");
    }

    private static String describeHttp(AlertSignal signal) {
        return signal.httpCode() == null ? " (no response)" : " (HTTP " + signal.httpCode() + ")";
    }

    public record Verdict(boolean breached, String reason) {

        static Verdict breach(String reason) {
            return new Verdict(true, reason);
        }

        static Verdict ok() {
            return new Verdict(false, null);
        }
    }
}
