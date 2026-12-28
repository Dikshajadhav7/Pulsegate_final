package io.pulsegate.alert.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import io.pulsegate.alert.dto.IncidentDtos;
import io.pulsegate.alert.model.AlertRule;
import io.pulsegate.alert.model.Incident;
import io.pulsegate.alert.model.IncidentEvent;
import io.pulsegate.alert.repository.IncidentEventRepository;
import io.pulsegate.alert.repository.IncidentRepository;
import io.pulsegate.alert.repository.RuleStateRepository;
import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.common.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Incident lifecycle: OPEN on the first FIRING decision for a rule, RESOLVED
 * on the first CLEAR after it, or by hand. Everything here runs inside the
 * caller's transaction; announcements go out after commit through
 * {@link IncidentLifecycleEvent}.
 */
@Service
@Transactional(readOnly = true)
public class IncidentService {

    private static final Logger log = LoggerFactory.getLogger(IncidentService.class);
    private static final int MAX_PAGE = 200;

    private final IncidentRepository incidentRepository;
    private final IncidentEventRepository eventRepository;
    private final RuleStateRepository ruleStateRepository;
    private final CascadingFailureService cascadingFailureService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public IncidentService(
            IncidentRepository incidentRepository,
            IncidentEventRepository eventRepository,
            RuleStateRepository ruleStateRepository,
            CascadingFailureService cascadingFailureService,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.incidentRepository = incidentRepository;
        this.eventRepository = eventRepository;
        this.ruleStateRepository = ruleStateRepository;
        this.cascadingFailureService = cascadingFailureService;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public void apply(List<AlertEvaluationService.RuleDecision> decisions) {
        for (AlertEvaluationService.RuleDecision decision : decisions) {
            switch (decision.outcome()) {
                case FIRING -> onFiring(decision);
                case CLEAR -> onClear(decision);
                case PENDING -> {
                }
            }
        }
    }

    /**
     * Idempotent: an already-open incident absorbs further FIRING decisions.
     * The one change they can cause is lifting suppression once nothing
     * upstream is failing any more, because the endpoint is then failing on
     * its own and someone needs to hear about it.
     */
    void onFiring(AlertEvaluationService.RuleDecision decision) {
        AlertRule rule = decision.rule();
        Instant observedAt = decision.signal().observedAt();
        Optional<Incident> existing = incidentRepository.findOpenByRuleId(rule.getId());
        if (existing.isPresent()) {
            Incident incident = existing.get();
            if (incident.isSuppressed()
                    && cascadingFailureService.findRootCause(incident.getWorkspaceId(), incident.getEndpointId()).isEmpty()) {
                incident.unsuppress();
                record(incident, observedAt, IncidentEvent.Type.UNSUPPRESSED, "Upstream incidents resolved while this endpoint kept failing");
                fire(incident, observedAt);
            }
            return;
        }

        Optional<Incident> rootCause = cascadingFailureService.findRootCause(rule.getWorkspaceId(), rule.getEndpointId());
        Incident incident = incidentRepository.save(
                Incident.open(rule, observedAt, decision.reason(), rootCause.map(Incident::rootIncidentId).orElse(null)));
        record(incident, observedAt, IncidentEvent.Type.OPENED, decision.reason());
        if (rootCause.isPresent()) {
            Incident root = rootCause.get();
            record(incident, observedAt, IncidentEvent.Type.SUPPRESSED,
                    "Upstream endpoint " + root.getEndpointId() + " has open incident #" + root.rootIncidentId());
            log.info("Opened incident {} for rule {} suppressed by incident {}", incident.getId(), rule.getId(), root.rootIncidentId());
        } else {
            log.info("Opened incident {} for rule {}: {}", incident.getId(), rule.getId(), decision.reason());
            fire(incident, observedAt);
        }
    }

    void onClear(AlertEvaluationService.RuleDecision decision) {
        incidentRepository.findOpenByRuleId(decision.rule().getId()).ifPresent(incident ->
                resolve(incident, decision.signal().observedAt(), Incident.Resolution.RECOVERED, null, "Condition cleared"));
    }

    /**
     * The rule's breach count is reset as well, so a failure that is still
     * going on has to breach the rule's full run of consecutive checks again
     * before a new incident opens, rather than reopening on the next probe.
     */
    @Transactional
    public IncidentDtos.Summary resolveManually(long incidentId, CallerIdentity caller) {
        Incident incident = requireVisible(incidentId, caller);
        if (!incident.isOpen()) {
            throw ApiException.conflict("Incident " + incidentId + " is already resolved");
        }
        String actor = caller.userId() != null ? "user " + caller.userId() : "API key " + caller.apiKeyId();
        resolve(incident, clock.instant(), Incident.Resolution.MANUAL, caller.userId(), "Resolved by " + actor);
        ruleStateRepository.reset(incident.getRuleId());
        return IncidentDtos.Summary.from(incident);
    }

    /** Closes the rule's open incident when the rule is changed, disabled or deleted. */
    @Transactional
    public void closeForRule(long ruleId, Incident.Resolution resolution) {
        incidentRepository.findOpenByRuleId(ruleId).ifPresent(incident ->
                resolve(incident, clock.instant(), resolution, null,
                        resolution == Incident.Resolution.RULE_REMOVED ? "Alert rule disabled or deleted" : "Alert rule changed"));
    }

    public List<IncidentDtos.Summary> list(long workspaceId, Incident.Status status, int limit, CallerIdentity caller) {
        caller.requireWorkspace(workspaceId);
        PageRequest page = PageRequest.of(0, Math.min(Math.max(limit, 1), MAX_PAGE));
        List<Incident> incidents = status == null
                ? incidentRepository.findByWorkspaceIdOrderByStartedAtDescIdDesc(workspaceId, page)
                : incidentRepository.findByWorkspaceIdAndStatusOrderByStartedAtDescIdDesc(workspaceId, status, page);
        return incidents.stream().map(IncidentDtos.Summary::from).toList();
    }

    public IncidentDtos.Detail get(long incidentId, CallerIdentity caller) {
        Incident incident = requireVisible(incidentId, caller);
        List<IncidentDtos.TimelineEntry> timeline = eventRepository.findByIncidentIdOrderByOccurredAtAscIdAsc(incidentId).stream()
                .map(IncidentDtos.TimelineEntry::from)
                .toList();
        return new IncidentDtos.Detail(IncidentDtos.Summary.from(incident), timeline);
    }

    /** Puts a delivery outcome on the incident's timeline; runs after the send, in its own transaction. */
    @Transactional
    public void recordNotification(long incidentId, boolean delivered, String detail) {
        eventRepository.save(new IncidentEvent(incidentId, clock.instant(),
                delivered ? IncidentEvent.Type.NOTIFIED : IncidentEvent.Type.NOTIFICATION_FAILED, detail));
    }

    /** Incidents in other workspaces answer 404, so their ids cannot be probed. */
    Incident requireVisible(long incidentId, CallerIdentity caller) {
        return incidentRepository.findById(incidentId)
                .filter(incident -> caller.workspaceIds().contains(incident.getWorkspaceId()))
                .orElseThrow(() -> ApiException.notFound("Incident", incidentId));
    }

    private void resolve(Incident incident, Instant at, Incident.Resolution resolution, Long userId, String detail) {
        incident.resolve(at, resolution, userId);
        record(incident, incident.getResolvedAt(), IncidentEvent.Type.RESOLVED, detail);
        log.info("Resolved incident {} ({})", incident.getId(), resolution);
        if (incident.isAlerted()) {
            eventPublisher.publishEvent(IncidentLifecycleEvent.Resolved.of(incident));
        }
    }

    private void fire(Incident incident, Instant firedAt) {
        eventPublisher.publishEvent(IncidentLifecycleEvent.Fired.of(incident, firedAt));
    }

    private void record(Incident incident, Instant at, IncidentEvent.Type type, String detail) {
        eventRepository.save(new IncidentEvent(incident.getId(), at, type, detail));
    }
}
