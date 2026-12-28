package io.pulsegate.alert.dto;

import java.time.Instant;
import java.util.List;

import io.pulsegate.alert.model.Incident;
import io.pulsegate.alert.model.IncidentEvent;
import io.pulsegate.alert.model.Severity;

public final class IncidentDtos {

    private IncidentDtos() {
    }

    public record Summary(
            long id,
            long workspaceId,
            long endpointId,
            long ruleId,
            Severity severity,
            String condition,
            Incident.Status status,
            Instant startedAt,
            Instant resolvedAt,
            String description,
            Incident.Resolution resolution,
            Long resolvedByUserId,
            Long suppressedByIncidentId,
            boolean alerted) {

        public static Summary from(Incident incident) {
            return new Summary(incident.getId(), incident.getWorkspaceId(), incident.getEndpointId(), incident.getRuleId(),
                    incident.getSeverity(), incident.getCondition(), incident.getStatus(), incident.getStartedAt(),
                    incident.getResolvedAt(), incident.getDescription(), incident.getResolution(),
                    incident.getResolvedByUserId(), incident.getSuppressedByIncidentId(), incident.isAlerted());
        }
    }

    public record Detail(Summary incident, List<TimelineEntry> timeline) {
    }

    public record TimelineEntry(Instant occurredAt, IncidentEvent.Type type, String detail) {

        public static TimelineEntry from(IncidentEvent event) {
            return new TimelineEntry(event.getOccurredAt(), event.getType(), event.getDetail());
        }
    }
}
