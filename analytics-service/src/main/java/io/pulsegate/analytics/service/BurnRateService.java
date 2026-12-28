package io.pulsegate.analytics.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.pulsegate.analytics.dto.SlaDtos;
import io.pulsegate.analytics.kafka.BurnRateEvent;
import io.pulsegate.analytics.kafka.BurnRateProducer;
import io.pulsegate.analytics.model.BurnRate;
import io.pulsegate.analytics.model.SlaPolicy;
import io.pulsegate.analytics.repository.BurnRateRepository;
import io.pulsegate.analytics.repository.ProbeResultRepository;
import io.pulsegate.analytics.repository.SlaPolicyRepository;
import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.common.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class BurnRateService {

    private static final Logger log = LoggerFactory.getLogger(BurnRateService.class);

    private final SlaPolicyRepository policyRepository;
    private final BurnRateRepository burnRateRepository;
    private final ProbeResultRepository probeResultRepository;
    private final SlaPolicyService policyService;
    private final BurnRateProducer producer;
    private final Clock clock;
    private final Counter evaluationFailures;

    public BurnRateService(
            SlaPolicyRepository policyRepository,
            BurnRateRepository burnRateRepository,
            ProbeResultRepository probeResultRepository,
            SlaPolicyService policyService,
            BurnRateProducer producer,
            Clock clock,
            MeterRegistry meterRegistry) {
        this.policyRepository = policyRepository;
        this.burnRateRepository = burnRateRepository;
        this.probeResultRepository = probeResultRepository;
        this.policyService = policyService;
        this.producer = producer;
        this.clock = clock;
        this.evaluationFailures = Counter.builder("pulsegate.analytics.burnrate.failures")
                .description("Policy evaluations that failed and were skipped for this cycle")
                .register(meterRegistry);
    }

    /**
     * One failing policy must not starve the rest, so failures are counted
     * and skipped; the next cycle retries every policy anyway.
     */
    public int computeAll() {
        Instant now = clock.instant();
        List<SlaPolicy> policies = policyRepository.findAll();
        int published = 0;
        for (SlaPolicy policy : policies) {
            try {
                if (computeAndPublish(policy, now)) {
                    published++;
                }
            } catch (RuntimeException exception) {
                evaluationFailures.increment();
                log.warn("Burn-rate evaluation failed for policy {}", policy.getId(), exception);
            }
        }
        log.debug("Evaluated {} SLA policies, published {} burn-rate events", policies.size(), published);
        return published;
    }

    /**
     * Publishes on every cycle a policy is in breach, and once more on the
     * cycle it recovers. The repeats are what let the alert engine treat the
     * stream as level-triggered: a lost event or a restarted consumer catches
     * up within a minute. The recovery event is what lets it resolve.
     *
     * @return whether an event was published
     */
    boolean computeAndPublish(SlaPolicy policy, Instant now) {
        BurnRateCalculator.Evaluation evaluation = evaluate(policy, now);
        boolean wasExceeded = burnRateRepository.findFirstByPolicyIdOrderByComputedAtDesc(policy.getId())
                .map(BurnRate::isThresholdExceeded)
                .orElse(false);
        burnRateRepository.save(new BurnRate(policy.getId(), now, evaluation.longBurnRate(), evaluation.thresholdExceeded()));

        if (!evaluation.thresholdExceeded() && !wasExceeded) {
            return false;
        }
        if (evaluation.thresholdExceeded() && !wasExceeded) {
            log.info("SLA policy {} for endpoint {} entered breach: burn rate {} over threshold {}",
                    policy.getId(), policy.getEndpointId(), evaluation.longBurnRate(), evaluation.threshold());
        } else if (!evaluation.thresholdExceeded()) {
            log.info("SLA policy {} for endpoint {} recovered", policy.getId(), policy.getEndpointId());
        }
        try {
            producer.publish(new BurnRateEvent(policy.getId(), policy.getEndpointId(), policy.getWorkspaceId(), now,
                    evaluation.longBurnRate(), evaluation.thresholdExceeded(), policy.getErrorBudgetPercent(),
                    policy.getPeriodHours()));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception exception) {
            // Only reachable if the producer's fallback itself fails; the next cycle publishes again.
            log.warn("Could not publish burn rate for policy {}: {}", policy.getId(), exception.toString());
            return false;
        }
        return true;
    }

    /** Computed on request rather than read from the last stored row, so it is never up to a minute stale. */
    public SlaDtos.BurnRateStatus current(long policyId, CallerIdentity caller) {
        SlaPolicy policy = policyService.requireVisible(policyId, caller);
        Instant now = clock.instant();
        BurnRateCalculator.Evaluation evaluation = evaluate(policy, now);
        return new SlaDtos.BurnRateStatus(policy.getId(), policy.getEndpointId(), evaluation.longBurnRate(),
                evaluation.shortBurnRate(), evaluation.threshold(), evaluation.thresholdExceeded(),
                evaluation.remainingBudgetPercent(), now);
    }

    public List<SlaDtos.BurnRatePoint> history(long policyId, String period, CallerIdentity caller) {
        Duration window = TimeWindows.parse(period);
        if (window.compareTo(RetentionJob.BURN_RATE_RETENTION) > 0) {
            throw ApiException.badRequest("Burn-rate history is kept for " + RetentionJob.BURN_RATE_RETENTION.toDays() + " days");
        }
        SlaPolicy policy = policyService.requireVisible(policyId, caller);
        return burnRateRepository
                .findByPolicyIdAndComputedAtGreaterThanEqualOrderByComputedAtAsc(policy.getId(), clock.instant().minus(window))
                .stream()
                .map(rate -> new SlaDtos.BurnRatePoint(rate.getComputedAt(), rate.getBurnRate(), rate.isThresholdExceeded()))
                .toList();
    }

    BurnRateCalculator.Evaluation evaluate(SlaPolicy policy, Instant now) {
        BurnRateCalculator.WindowCounts counts = probeResultRepository.windowCounts(
                policy.getWorkspaceId(),
                policy.getEndpointId(),
                now.minus(BurnRateCalculator.SHORT_WINDOW),
                now.minus(BurnRateCalculator.LONG_WINDOW),
                now.minus(Duration.ofHours(policy.getPeriodHours())));
        return BurnRateCalculator.evaluate(policy.getErrorBudgetPercent(), policy.getPeriodHours(), counts);
    }
}
