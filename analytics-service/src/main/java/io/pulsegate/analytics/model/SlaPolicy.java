package io.pulsegate.analytics.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "sla_policies")
public class SlaPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private Long workspaceId;

    @Column(name = "endpoint_id", nullable = false, updatable = false)
    private Long endpointId;

    @Column(name = "error_budget_percent", nullable = false)
    private double errorBudgetPercent;

    @Column(name = "period_hours", nullable = false)
    private int periodHours;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SlaPolicy() {
    }

    public SlaPolicy(long workspaceId, long endpointId, double errorBudgetPercent, int periodHours, Instant createdAt) {
        this.workspaceId = workspaceId;
        this.endpointId = endpointId;
        this.errorBudgetPercent = errorBudgetPercent;
        this.periodHours = periodHours;
        this.createdAt = createdAt;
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

    public double getErrorBudgetPercent() {
        return errorBudgetPercent;
    }

    public int getPeriodHours() {
        return periodHours;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
