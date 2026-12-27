package io.pulsegate.probe.scheduler;

import java.time.Instant;

import io.pulsegate.probe.repository.ProbeJobRepository;
import io.pulsegate.probe.service.ProbeService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.quartz.QuartzJobBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Instantiated per firing by Spring's job factory, which autowires the
 * constructor. DisallowConcurrentExecution stops a slow target from stacking
 * up overlapping probes of the same endpoint, across all cluster nodes.
 */
@DisallowConcurrentExecution
public class ProbeExecutionJob extends QuartzJobBean {

    private static final Logger log = LoggerFactory.getLogger(ProbeExecutionJob.class);

    private final ProbeService probeService;
    private final ProbeJobRepository probeJobRepository;
    private final TransactionTemplate transactionTemplate;

    public ProbeExecutionJob(
            ProbeService probeService,
            ProbeJobRepository probeJobRepository,
            TransactionTemplate transactionTemplate) {
        this.probeService = probeService;
        this.probeJobRepository = probeJobRepository;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    protected void executeInternal(JobExecutionContext context) {
        long endpointId = context.getMergedJobDataMap().getLong(ProbeScheduler.ENDPOINT_ID_KEY);
        try {
            probeService.runScheduled(endpointId);
        } catch (RuntimeException exception) {
            // Never let an exception escape to Quartz: it would be logged and
            // swallowed anyway, and the next firing must still happen.
            log.error("Probe execution failed for endpoint {}", endpointId, exception);
        } finally {
            Instant nextRun = context.getNextFireTime() == null ? null : context.getNextFireTime().toInstant();
            transactionTemplate.executeWithoutResult(status -> probeJobRepository.updateNextRun(endpointId, nextRun));
        }
    }
}
