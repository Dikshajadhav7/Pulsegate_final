package io.pulsegate.analytics.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "burn_rates")
public class BurnRate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "policy_id", nullable = false, updatable = false)
    private Long policyId;

    @Column(name = "computed_at", nullable = false, updatable = false)
    private Instant computedAt;

    @Column(name = "burn_rate")
    private Double burnRate;

    @Column(name = "threshold_exceeded", nullable = false)
    private boolean thresholdExceeded;

    protected BurnRate() {
    }

    public BurnRate(long policyId, Instant computedAt, Double burnRate, boolean thresholdExceeded) {
        this.policyId = policyId;
        this.computedAt = computedAt;
        this.burnRate = burnRate;
        this.thresholdExceeded = thresholdExceeded;
    }

    public Long getId() {
        return id;
    }

    public Long getPolicyId() {
        return policyId;
    }

    public Instant getComputedAt() {
        return computedAt;
    }

    public Double getBurnRate() {
        return burnRate;
    }

    public boolean isThresholdExceeded() {
        return thresholdExceeded;
    }
}
