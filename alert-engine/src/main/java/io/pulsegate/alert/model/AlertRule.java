package io.pulsegate.alert.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(name = "alert_rules")
@SQLRestriction("deleted = false")
public class AlertRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private Long workspaceId;

    @Column(name = "endpoint_id", nullable = false)
    private Long endpointId;

    @Enumerated(EnumType.STRING)
    @Column(name = "condition", nullable = false)
    private AlertCondition condition;

    @Column(name = "threshold", nullable = false)
    private int threshold;

    @Column(name = "consecutive_checks", nullable = false)
    private int consecutiveChecks;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false)
    private Severity severity;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AlertRule() {
    }

    public AlertRule(long workspaceId, RuleSpec spec, Instant createdAt) {
        this.workspaceId = workspaceId;
        this.createdAt = createdAt;
        apply(spec);
    }

    public void apply(RuleSpec spec) {
        this.endpointId = spec.endpointId();
        this.condition = spec.condition();
        this.threshold = spec.threshold();
        this.consecutiveChecks = spec.consecutiveChecks();
        this.severity = spec.severity();
        this.active = spec.active();
    }

    /** The rule's editable fields, already validated and defaulted. */
    public record RuleSpec(
            long endpointId,
            AlertCondition condition,
            int threshold,
            int consecutiveChecks,
            Severity severity,
            boolean active) {
    }

    /** Short form shown in lists and carried on alert.fired, such as LATENCY>1000. */
    public String conditionLabel() {
        return conditionLabel(condition, threshold);
    }

    public static String conditionLabel(AlertCondition condition, int threshold) {
        return switch (condition) {
            case LATENCY -> "LATENCY>" + threshold;
            case BURN_RATE -> threshold == 0 ? "BURN_RATE" : "BURN_RATE>=" + threshold;
            default -> condition.name();
        };
    }

    public Long getId() {
        return id;
    }

    public Long getWorkspaceId() {
        return workspaceId;
    }

    public Long getEndpointId() {
        return endpointId;
    }

    public AlertCondition getCondition() {
        return condition;
    }

    public int getThreshold() {
        return threshold;
    }

    public int getConsecutiveChecks() {
        return consecutiveChecks;
    }

    public Severity getSeverity() {
        return severity;
    }

    public boolean isActive() {
        return active;
    }

    /** Soft delete: the row stays for the incidents that reference it, and disappears from every query. */
    public void markDeleted() {
        this.deleted = true;
        this.active = false;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
