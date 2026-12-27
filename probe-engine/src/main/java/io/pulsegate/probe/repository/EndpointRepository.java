package io.pulsegate.probe.repository;

import java.util.List;

import io.pulsegate.probe.model.Endpoint;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EndpointRepository extends JpaRepository<Endpoint, Long> {

    List<Endpoint> findByWorkspaceIdOrderByNameAsc(long workspaceId);
}
