package io.pulsegate.analytics.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import io.pulsegate.analytics.model.BurnRate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface BurnRateRepository extends JpaRepository<BurnRate, Long> {

    Optional<BurnRate> findFirstByPolicyIdOrderByComputedAtDesc(long policyId);

    List<BurnRate> findByPolicyIdAndComputedAtGreaterThanEqualOrderByComputedAtAsc(long policyId, Instant since);

    @Modifying
    @Query("delete from BurnRate rate where rate.computedAt < :cutoff")
    int deleteOlderThan(Instant cutoff);
}
