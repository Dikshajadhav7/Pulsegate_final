package io.pulsegate.alert.repository;

import java.util.List;

import io.pulsegate.alert.model.AlertRule;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertRuleRepository extends JpaRepository<AlertRule, Long> {

    List<AlertRule> findByWorkspaceIdOrderByIdAsc(long workspaceId);

    long countByWorkspaceId(long workspaceId);

    /** Workspace is part of the lookup so an event can only ever trigger rules of the workspace it belongs to. */
    List<AlertRule> findByEndpointIdAndWorkspaceIdAndActiveTrue(long endpointId, long workspaceId);
}
