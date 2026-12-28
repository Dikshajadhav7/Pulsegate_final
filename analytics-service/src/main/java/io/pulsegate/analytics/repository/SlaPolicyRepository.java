package io.pulsegate.analytics.repository;

import java.util.List;

import io.pulsegate.analytics.model.SlaPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SlaPolicyRepository extends JpaRepository<SlaPolicy, Long> {

    List<SlaPolicy> findByWorkspaceIdOrderByIdAsc(long workspaceId);
}
