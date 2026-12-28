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

@Entity
@Table(name = "incidents")
public class Incident {

    public enum Status {
        OPEN,
        RESOLVED
    }

    public enum Resolution {
        /** The rule's condition stopped breaching. */
        RECOVERED,
        MANUAL,
        /** The rule now watches for something else, so this incident no longer describes it. */
        RULE_CHANGED,
        RULE_REMOVED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private Long workspaceId;

    @Column(name = "endpoint_id", nullable = false, updatable = false)
    private Long endpointId;

    @Column(name = "rule_id", nullable = false, updatable = false)
    private Long ruleId;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, updatable = false)
    private Severity severity;

    @Column(name = "condition", nullable = false, updatable = false)
    private String condition;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "description")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private Status status;

    @Enumerated(EnumType.STRING)
    @Column(name = "resolution")
    private Resolution resolution;

    @Column(name = "resolved_by_user_id")
    private Long resolvedByUserId;

    @Column(name = "suppressed_by_incident_id")
    private Long suppressedByIncidentId;

    @Column(name = "alerted", nullable = false)
    private boolean alerted;

    protected Incident() {
    }

    public static Incident open(AlertRule rule, Instant startedAt, String description, Long suppressedByIncidentId) {
        Incident incident = new Incident();
        incident.workspaceId = rule.getWorkspaceId();
        incident.endpointId = rule.getEndpointId();
        incident.ruleId = rule.getId();
        incident.severity = rule.getSeverity();
        incident.condition = rule.conditionLabel();
        incident.startedAt = startedAt;
        incident.description = description;
        incident.status = Status.OPEN;
        incident.suppressedByIncidentId = suppressedByIncidentId;
        incident.alerted = suppressedByIncidentId == null;
        return incident;
    }

    public void resolve(Instant at, Resolution resolution, Long userId) {
        this.status = Status.RESOLVED;
        // A recovery observed with a timestamp earlier than the start (clock
        // skew between probe workers) would otherwise violate started <= resolved.
        this.resolvedAt = at.isBefore(startedAt) ? startedAt : at;
        this.resolution = resolution;
        this.resolvedByUserId = userId;
    }

    /** The upstream cause has cleared but this endpoint is still failing in its own right. */
    public void unsuppress() {
        this.suppressedByIncidentId = null;
        this.alerted = true;
    }

    public boolean isOpen() {
        return status == Status.OPEN;
    }

    public boolean isSuppressed() {
        return suppressedByIncidentId != null;
    }

    /** The incident that explains this one: its own root when it is itself suppressed. */
    public long rootIncidentId() {
        return suppressedByIncidentId != null ? suppressedByIncidentId : id;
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

    public Long getRuleId() {
        return ruleId;
    }

    public Severity getSeverity() {
        return severity;
    }

    public String getCondition() {
        return condition;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public String getDescription() {
        return description;
    }

    public Status getStatus() {
        return status;
    }

    public Resolution getResolution() {
        return resolution;
    }

    public Long getResolvedByUserId() {
        return resolvedByUserId;
    }

    public Long getSuppressedByIncidentId() {
        return suppressedByIncidentId;
    }

    public boolean isAlerted() {
        return alerted;
    }
}
