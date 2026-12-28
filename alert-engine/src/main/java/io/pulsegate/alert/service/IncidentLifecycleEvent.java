package io.pulsegate.alert.service;

import java.time.Instant;

import io.pulsegate.alert.model.Incident;
import io.pulsegate.alert.model.Severity;

/**
 * Raised inside the transaction that changes an incident and delivered only
 * after it commits, so nothing is announced for a change that rolled back.
 */
public sealed interface IncidentLifecycleEvent {

    long incidentId();

    record Fired(
            long incidentId,
            long ruleId,
            long endpointId,
            long workspaceId,
            Severity severity,
            String condition,
            String description,
            Instant firedAt) implements IncidentLifecycleEvent {

        static Fired of(Incident incident, Instant firedAt) {
            return new Fired(incident.getId(), incident.getRuleId(), incident.getEndpointId(), incident.getWorkspaceId(),
                    incident.getSeverity(), incident.getCondition(), incident.getDescription(), firedAt);
        }
    }

    record Resolved(
            long incidentId,
            long endpointId,
            long workspaceId,
            String condition,
            Incident.Resolution resolution,
            Instant startedAt,
            Instant resolvedAt) implements IncidentLifecycleEvent {

        static Resolved of(Incident incident) {
            return new Resolved(incident.getId(), incident.getEndpointId(), incident.getWorkspaceId(), incident.getCondition(),
                    incident.getResolution(), incident.getStartedAt(), incident.getResolvedAt());
        }
    }
}
