package io.pulsegate.probe.scheduler;

import java.text.ParseException;
import java.time.Instant;
import java.util.Date;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

import io.pulsegate.probe.model.Endpoint;
import io.pulsegate.probe.model.ProbeJob;
import io.pulsegate.probe.repository.ProbeJobRepository;
import org.quartz.CronExpression;
import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quartz uses the application DataSource through Spring's
 * LocalDataSourceJobStore, so job changes commit or roll back together with
 * the endpoint row that caused them.
 */
@Component
public class ProbeScheduler {

    private static final Logger log = LoggerFactory.getLogger(ProbeScheduler.class);
    static final String JOB_GROUP = "endpoint-probes";
    static final String ENDPOINT_ID_KEY = "endpointId";
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private final Scheduler scheduler;
    private final ProbeJobRepository probeJobRepository;

    public ProbeScheduler(Scheduler scheduler, ProbeJobRepository probeJobRepository) {
        this.scheduler = scheduler;
        this.probeJobRepository = probeJobRepository;
    }

    @Transactional
    public void schedule(Endpoint endpoint) {
        long endpointId = endpoint.getId();
        String cronSpec = ProbeSchedule.cronFor(endpointId, endpoint.getFrequencyMinutes());
        JobKey jobKey = jobKey(endpointId);

        JobDetail job = JobBuilder.newJob(ProbeExecutionJob.class)
                .withIdentity(jobKey)
                .usingJobData(ENDPOINT_ID_KEY, endpointId)
                .build();
        // A probe that missed its slot (scheduler down, pool saturated) is
        // dropped rather than replayed: a burst of stale checks after an
        // outage would skew latency data without saying anything current.
        Trigger trigger = TriggerBuilder.newTrigger()
                .withIdentity(jobKey.getName(), JOB_GROUP)
                .forJob(jobKey)
                .withSchedule(CronScheduleBuilder.cronSchedule(cronSpec)
                        .inTimeZone(UTC)
                        .withMisfireHandlingInstructionDoNothing())
                .build();

        try {
            scheduler.scheduleJob(job, Set.of(trigger), true);
        } catch (SchedulerException exception) {
            throw new IllegalStateException("Failed to schedule probes for endpoint " + endpointId, exception);
        }

        Instant nextRun = nextFireTime(cronSpec);
        ProbeJob probeJob = probeJobRepository.findByEndpointId(endpointId)
                .map(existing -> {
                    existing.reschedule(cronSpec, nextRun);
                    return existing;
                })
                .orElseGet(() -> new ProbeJob(UUID.randomUUID(), endpointId, cronSpec, nextRun));
        probeJobRepository.save(probeJob);
        log.info("Scheduled endpoint {} with cron '{}', next run {}", endpointId, cronSpec, nextRun);
    }

    @Transactional
    public void unschedule(long endpointId) {
        try {
            scheduler.deleteJob(jobKey(endpointId));
        } catch (SchedulerException exception) {
            throw new IllegalStateException("Failed to unschedule endpoint " + endpointId, exception);
        }
    }

    public boolean isScheduled(long endpointId) {
        try {
            return scheduler.checkExists(jobKey(endpointId));
        } catch (SchedulerException exception) {
            throw new IllegalStateException("Failed to query schedule for endpoint " + endpointId, exception);
        }
    }

    static JobKey jobKey(long endpointId) {
        return JobKey.jobKey("endpoint-" + endpointId, JOB_GROUP);
    }

    private static Instant nextFireTime(String cronSpec) {
        try {
            CronExpression expression = new CronExpression(cronSpec);
            expression.setTimeZone(UTC);
            Date next = expression.getNextValidTimeAfter(new Date());
            return next == null ? null : next.toInstant();
        } catch (ParseException exception) {
            throw new IllegalStateException("Generated an invalid cron expression: " + cronSpec, exception);
        }
    }
}
