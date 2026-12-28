package io.pulsegate.probe.repository;

import java.util.List;

import io.pulsegate.probe.model.ChainStep;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ChainStepRepository extends JpaRepository<ChainStep, Long> {

    List<ChainStep> findByEndpointIdOrderByStepOrderAsc(long endpointId);

    @Modifying(flushAutomatically = true)
    @Query("delete from ChainStep step where step.endpointId = :endpointId")
    int deleteByEndpointId(long endpointId);
}
