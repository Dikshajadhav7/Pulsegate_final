package io.pulsegate.alert.dto;

import java.time.Instant;

import io.pulsegate.alert.model.AlertCondition;
import io.pulsegate.alert.model.AlertRule;
import io.pulsegate.alert.model.Severity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public final class AlertRuleDtos {

    /** Ten minutes; a probe request times out long before a latency this high could be observed. */
    public static final int MAX_THRESHOLD = 600_000;

    private AlertRuleDtos() {
    }

    public record CreateRequest(
            @NotNull @Positive Long workspaceId,
            @NotNull @Positive Long endpointId,
            @NotNull AlertCondition condition,
            @Min(0) @Max(MAX_THRESHOLD) Integer threshold,
            @Min(1) @Max(20) Integer consecutiveChecks,
            Severity severity,
            Boolean active) {
    }

    /** Full replacement of the editable fields; the workspace of a rule never changes. */
    public record UpdateRequest(
            @NotNull @Positive Long endpointId,
            @NotNull AlertCondition condition,
            @Min(0) @Max(MAX_THRESHOLD) Integer threshold,
            @Min(1) @Max(20) Integer consecutiveChecks,
            Severity severity,
            Boolean active) {
    }

    public record RuleCreated(long ruleId) {
    }

    public record Rule(
            long id,
            long workspaceId,
            long endpointId,
            AlertCondition condition,
            String conditionLabel,
            int threshold,
            int consecutiveChecks,
            Severity severity,
            boolean active,
            Instant createdAt) {

        public static Rule from(AlertRule rule) {
            return new Rule(rule.getId(), rule.getWorkspaceId(), rule.getEndpointId(), rule.getCondition(),
                    rule.conditionLabel(), rule.getThreshold(), rule.getConsecutiveChecks(), rule.getSeverity(),
                    rule.isActive(), rule.getCreatedAt());
        }
    }

    /**
     * Dry run of a condition against a hand-written observation, behind the
     * console's test button. Only the fields the condition reads matter.
     */
    public record TestRequest(
            @NotNull AlertCondition condition,
            @Min(0) @Max(MAX_THRESHOLD) Integer threshold,
            @NotNull @Valid Sample sample) {
    }

    public record Sample(
            String status,
            @Min(100) @Max(599) Integer httpCode,
            @Min(0) Long latencyMs,
            @Min(0) Double burnRate,
            Boolean thresholdExceeded) {
    }

    public record TestResult(String conditionLabel, boolean breached, String reason) {
    }
}
