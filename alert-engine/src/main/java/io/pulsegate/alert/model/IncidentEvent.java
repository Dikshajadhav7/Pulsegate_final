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

/** One entry on an incident's timeline. */
@Entity
@Table(name = "incident_events")
public class IncidentEvent {

    public enum Type {
        OPENED,
        SUPPRESSED,
        UNSUPPRESSED,
        NOTIFIED,
        NOTIFICATION_FAILED,
        RESOLVED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id", nullable = false, updatable = false)
    private Long incidentId;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false)
    private Type type;

    @Column(name = "detail", updatable = false)
    private String detail;

    protected IncidentEvent() {
    }

    public IncidentEvent(long incidentId, Instant occurredAt, Type type, String detail) {
        this.incidentId = incidentId;
        this.occurredAt = occurredAt;
        this.type = type;
        this.detail = detail;
    }

    public Long getId() {
        return id;
    }

    public Long getIncidentId() {
        return incidentId;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Type getType() {
        return type;
    }

    public String getDetail() {
        return detail;
    }
}
