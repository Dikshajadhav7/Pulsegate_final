package io.pulsegate.analytics.service;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Every replica schedules the job; ShedLock lets one run it per tick. Without
 * the lock each replica would publish its own copy of every event.
 */
@Component
@ConditionalOnProperty(name = "pulsegate.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class BurnRateJob {

    private final BurnRateService burnRateService;

    public BurnRateJob(BurnRateService burnRateService) {
        this.burnRateService = burnRateService;
    }

    /**
     * lockAtLeastFor sits just under the interval so a replica whose clock
     * runs slightly ahead cannot start a second run in the same minute.
     */
    @Scheduled(cron = "${pulsegate.sla.burn-rate-cron:30 * * * * *}", zone = "UTC")
    @SchedulerLock(name = "burn-rate-computation", lockAtMostFor = "PT5M", lockAtLeastFor = "PT50S")
    public void run() {
        burnRateService.computeAll();
    }
}
