package io.pulsegate.probe.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import io.pulsegate.probe.model.ProbeJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ProbeJobRepository extends JpaRepository<ProbeJob, UUID> {

    Optional<ProbeJob> findByEndpointId(long endpointId);

    @Modifying
    @Query("update ProbeJob job set job.nextRun = :nextRun where job.endpointId = :endpointId")
    int updateNextRun(long endpointId, Instant nextRun);
}
