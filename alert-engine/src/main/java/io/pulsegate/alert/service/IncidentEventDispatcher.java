package io.pulsegate.alert.service;

import io.pulsegate.alert.kafka.AlertEventProducer;
import io.pulsegate.alert.kafka.OutboundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Announces incident changes once they are committed. Running after commit
 * means a rolled-back evaluation never produces an alert; the price is that
 * a crash between commit and send loses the announcement, which an outbox
 * table would close.
 */
@Component
public class IncidentEventDispatcher {

    private static final Logger log = LoggerFactory.getLogger(IncidentEventDispatcher.class);

    private final AlertEventProducer producer;

    public IncidentEventDispatcher(AlertEventProducer producer) {
        this.producer = producer;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFired(IncidentLifecycleEvent.Fired fired) {
        try {
            producer.publishFired(new OutboundEvents.AlertFired(fired.incidentId(), fired.ruleId(), fired.endpointId(),
                    fired.workspaceId(), fired.severity().name(), fired.condition(), fired.firedAt()));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            log.warn("Could not publish alert.fired for incident {}: {}", fired.incidentId(), exception.toString());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onResolved(IncidentLifecycleEvent.Resolved resolved) {
        try {
            producer.publishResolved(new OutboundEvents.AlertResolved(resolved.incidentId(), resolved.resolvedAt()));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            log.warn("Could not publish alert.resolved for incident {}: {}", resolved.incidentId(), exception.toString());
        }
    }
}
