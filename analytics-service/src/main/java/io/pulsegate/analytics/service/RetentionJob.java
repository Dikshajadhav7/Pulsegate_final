package io.pulsegate.analytics.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import io.pulsegate.analytics.repository.BurnRateRepository;
import io.pulsegate.analytics.repository.ChainResultRepository;
import io.pulsegate.analytics.repository.ProbeResultRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "pulsegate.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    /** Matches the longest SLA period and query window, so nothing a policy needs is deleted. */
    public static final Duration RESULT_RETENTION = TimeWindows.MAX_WINDOW;
    public static final Duration BURN_RATE_RETENTION = Duration.ofDays(7);

    private final ProbeResultRepository probeResultRepository;
    private final ChainResultRepository chainResultRepository;
    private final BurnRateRepository burnRateRepository;
    private final Clock clock;

    public RetentionJob(
            ProbeResultRepository probeResultRepository,
            ChainResultRepository chainResultRepository,
            BurnRateRepository burnRateRepository,
            Clock clock) {
        this.probeResultRepository = probeResultRepository;
        this.chainResultRepository = chainResultRepository;
        this.burnRateRepository = burnRateRepository;
        this.clock = clock;
    }

    /** Off-peak, and locked for long enough that a slow delete on a large table is not run twice. */
    @Scheduled(cron = "${pulsegate.retention.cron:0 17 3 * * *}", zone = "UTC")
    @SchedulerLock(name = "analytics-retention", lockAtMostFor = "PT1H", lockAtLeastFor = "PT5M")
    @Transactional
    public void purge() {
        Instant now = clock.instant();
        int probeRows = probeResultRepository.deleteOlderThan(now.minus(RESULT_RETENTION));
        int chainRows = chainResultRepository.deleteOlderThan(now.minus(RESULT_RETENTION));
        int burnRows = burnRateRepository.deleteOlderThan(now.minus(BURN_RATE_RETENTION));
        log.info("Retention purge removed {} probe results, {} chain results, {} burn-rate rows", probeRows, chainRows, burnRows);
    }
}
