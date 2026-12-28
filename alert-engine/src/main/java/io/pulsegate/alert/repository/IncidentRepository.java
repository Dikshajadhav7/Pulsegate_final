package io.pulsegate.alert.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import io.pulsegate.alert.model.Incident;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface IncidentRepository extends JpaRepository<Incident, Long> {

    @Query("select incident from Incident incident where incident.ruleId = :ruleId and incident.status = 'OPEN'")
    Optional<Incident> findOpenByRuleId(long ruleId);

    /** Oldest first: the incident that started earliest is the likeliest root cause. */
    @Query("""
            select incident from Incident incident
            where incident.workspaceId = :workspaceId and incident.endpointId in :endpointIds and incident.status = 'OPEN'
            order by incident.startedAt asc, incident.id asc
            """)
    List<Incident> findOpenOnEndpoints(long workspaceId, Collection<Long> endpointIds);

    List<Incident> findByWorkspaceIdOrderByStartedAtDescIdDesc(long workspaceId, Pageable page);

    List<Incident> findByWorkspaceIdAndStatusOrderByStartedAtDescIdDesc(long workspaceId, Incident.Status status, Pageable page);

    long countByWorkspaceIdAndStatus(long workspaceId, Incident.Status status);
}
