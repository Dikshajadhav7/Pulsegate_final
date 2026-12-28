package io.pulsegate.alert.repository;

import java.util.List;

import io.pulsegate.alert.model.IncidentEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentEventRepository extends JpaRepository<IncidentEvent, Long> {

    List<IncidentEvent> findByIncidentIdOrderByOccurredAtAscIdAsc(long incidentId);
}
