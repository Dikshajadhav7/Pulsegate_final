package io.pulsegate.analytics.dto;

import java.time.Instant;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public final class SlaDtos {

    private SlaDtos() {
    }

    /**
     * @param errorBudgetPercent share of checks allowed to fail over the
     *                           period; 0.1 expresses a 99.9% objective
     */
    public record CreatePolicyRequest(
            @NotNull @Positive Long workspaceId,
            @NotNull @Positive Long endpointId,
            @NotNull
            @DecimalMin(value = "0.0", inclusive = false)
            @DecimalMax(value = "100.0", inclusive = false)
            Double errorBudgetPercent,
            @NotNull @Min(1) @Max(2160) Integer periodHours) {
    }

    public record PolicyCreated(long policyId) {
    }

    public record Policy(
            long policyId,
            long workspaceId,
            long endpointId,
            double errorBudgetPercent,
            int periodHours,
            Instant createdAt) {
    }

    /**
     * @param currentBurnRate burn rate over the one hour window; null when
     *                        there were no checks in it
     * @param remainingBudget percentage of the period's budget left; negative
     *                        once the objective has been missed, null with no data
     */
    public record BurnRateStatus(
            long policyId,
            long endpointId,
            Double currentBurnRate,
            Double shortWindowBurnRate,
            double threshold,
            boolean thresholdExceeded,
            Double remainingBudget,
            Instant computedAt) {
    }

    public record BurnRatePoint(Instant computedAt, Double burnRate, boolean thresholdExceeded) {
    }
}
