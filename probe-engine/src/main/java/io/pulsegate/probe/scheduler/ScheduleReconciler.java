package io.pulsegate.probe.scheduler;

import io.pulsegate.probe.model.Endpoint;
import io.pulsegate.probe.repository.EndpointRepository;
import org.quartz.ObjectAlreadyExistsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/**
 * Restores any endpoint whose Quartz job is missing, for example after the
 * qrtz_ tables were truncated or a schedule call failed after its endpoint
 * committed. Every replica runs this at startup; the existence check plus
 * replace-on-schedule makes concurrent runs harmless.
 */
@Component
public class ScheduleReconciler {

    private static final Logger log = LoggerFactory.getLogger(ScheduleReconciler.class);
    private static final int PAGE_SIZE = 500;

    private final EndpointRepository endpointRepository;
    private final ProbeScheduler probeScheduler;

    public ScheduleReconciler(EndpointRepository endpointRepository, ProbeScheduler probeScheduler) {
        this.endpointRepository = endpointRepository;
        this.probeScheduler = probeScheduler;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void reconcile() {
        int restored = 0;
        Page<Endpoint> page = endpointRepository.findAll(PageRequest.of(0, PAGE_SIZE, Sort.by("id")));
        while (true) {
            for (Endpoint endpoint : page) {
                if (restoreIfMissing(endpoint)) {
                    restored++;
                }
            }
            if (!page.hasNext()) {
                break;
            }
            page = endpointRepository.findAll(page.nextPageable());
        }
        if (restored > 0) {
            log.warn("Restored {} missing probe schedules", restored);
        }
    }

    private boolean restoreIfMissing(Endpoint endpoint) {
        try {
            if (probeScheduler.isScheduled(endpoint.getId())) {
                return false;
            }
            probeScheduler.schedule(endpoint);
            return true;
        } catch (IllegalStateException exception) {
            if (exception.getCause() instanceof ObjectAlreadyExistsException) {
                return false;
            }
            log.error("Could not restore schedule for endpoint {}", endpoint.getId(), exception);
            return false;
        }
    }
}
