package io.pulsegate.alert.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

import io.pulsegate.alert.dto.AlertRuleDtos;
import io.pulsegate.alert.model.AlertCondition;
import io.pulsegate.alert.model.AlertRule;
import io.pulsegate.alert.model.Incident;
import io.pulsegate.alert.model.AlertSignal;
import io.pulsegate.alert.model.Severity;
import io.pulsegate.alert.repository.AlertRuleRepository;
import io.pulsegate.alert.repository.RuleStateRepository;
import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.common.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The alert engine keeps no endpoint registry, so a rule's endpoint is not
 * checked against the probe engine. That is safe because rules are matched
 * on endpoint and workspace together: a rule naming another workspace's
 * endpoint can never see that endpoint's events.
 */
@Service
@Transactional(readOnly = true)
public class AlertRuleService {

    private static final Logger log = LoggerFactory.getLogger(AlertRuleService.class);
    private static final int MAX_RULES_PER_WORKSPACE = 500;

    private final AlertRuleRepository ruleRepository;
    private final RuleStateRepository ruleStateRepository;
    private final IncidentService incidentService;
    private final Clock clock;

    public AlertRuleService(
            AlertRuleRepository ruleRepository,
            RuleStateRepository ruleStateRepository,
            IncidentService incidentService,
            Clock clock) {
        this.ruleRepository = ruleRepository;
        this.ruleStateRepository = ruleStateRepository;
        this.incidentService = incidentService;
        this.clock = clock;
    }

    @Transactional
    public AlertRuleDtos.RuleCreated create(AlertRuleDtos.CreateRequest request, CallerIdentity caller) {
        caller.requireWorkspace(request.workspaceId());
        if (ruleRepository.countByWorkspaceId(request.workspaceId()) >= MAX_RULES_PER_WORKSPACE) {
            throw ApiException.conflict("Workspace already has the maximum of " + MAX_RULES_PER_WORKSPACE + " alert rules");
        }
        AlertRule.RuleSpec spec = toSpec(request.endpointId(), request.condition(), request.threshold(),
                request.consecutiveChecks(), request.severity(), request.active());
        AlertRule rule = ruleRepository.save(new AlertRule(request.workspaceId(), spec, clock.instant()));
        log.info("Created alert rule {} ({}) on endpoint {}", rule.getId(), rule.conditionLabel(), rule.getEndpointId());
        return new AlertRuleDtos.RuleCreated(rule.getId());
    }

    public List<AlertRuleDtos.Rule> list(long workspaceId, CallerIdentity caller) {
        caller.requireWorkspace(workspaceId);
        return ruleRepository.findByWorkspaceIdOrderByIdAsc(workspaceId).stream().map(AlertRuleDtos.Rule::from).toList();
    }

    public AlertRuleDtos.Rule get(long ruleId, CallerIdentity caller) {
        return AlertRuleDtos.Rule.from(requireVisible(ruleId, caller));
    }

    @Transactional
    public AlertRuleDtos.Rule update(long ruleId, AlertRuleDtos.UpdateRequest request, CallerIdentity caller) {
        AlertRule rule = requireVisible(ruleId, caller);
        AlertRule.RuleSpec spec = toSpec(request.endpointId(), request.condition(), request.threshold(),
                request.consecutiveChecks(), request.severity(), request.active());
        boolean semanticsChanged = rule.getEndpointId() != spec.endpointId()
                || rule.getCondition() != spec.condition()
                || rule.getThreshold() != spec.threshold();
        rule.apply(spec);
        if (!rule.isActive()) {
            incidentService.closeForRule(rule.getId(), Incident.Resolution.RULE_REMOVED);
            ruleStateRepository.reset(rule.getId());
        } else if (semanticsChanged) {
            incidentService.closeForRule(rule.getId(), Incident.Resolution.RULE_CHANGED);
            ruleStateRepository.reset(rule.getId());
        }
        return AlertRuleDtos.Rule.from(rule);
    }

    /** Soft delete, because incidents keep a foreign key to the rule that raised them. */
    @Transactional
    public void delete(long ruleId, CallerIdentity caller) {
        AlertRule rule = requireVisible(ruleId, caller);
        rule.markDeleted();
        incidentService.closeForRule(rule.getId(), Incident.Resolution.RULE_REMOVED);
        ruleStateRepository.reset(rule.getId());
    }

    public AlertRuleDtos.TestResult test(AlertRuleDtos.TestRequest request) {
        int threshold = validatedThreshold(request.condition(), request.threshold());
        AlertRuleDtos.Sample sample = request.sample();
        Instant now = clock.instant();
        AlertSignal signal = switch (request.condition().source()) {
            case PROBE -> AlertSignal.probe(0, 0, now, sample.status(), sample.httpCode(), sample.latencyMs());
            case CHAIN -> AlertSignal.chain(0, 0, now, sample.status());
            case BURN_RATE -> AlertSignal.burnRate(0, 0, now, sample.burnRate(), Boolean.TRUE.equals(sample.thresholdExceeded()));
        };
        ConditionEvaluator.Verdict verdict = ConditionEvaluator.evaluate(request.condition(), threshold, signal).orElseThrow();
        return new AlertRuleDtos.TestResult(
                AlertRule.conditionLabel(request.condition(), threshold), verdict.breached(), verdict.reason());
    }

    /** Rules in other workspaces answer 404, so their ids cannot be probed. */
    AlertRule requireVisible(long ruleId, CallerIdentity caller) {
        return ruleRepository.findById(ruleId)
                .filter(rule -> caller.workspaceIds().contains(rule.getWorkspaceId()))
                .orElseThrow(() -> ApiException.notFound("Alert rule", ruleId));
    }

    static AlertRule.RuleSpec toSpec(
            long endpointId, AlertCondition condition, Integer threshold, Integer consecutiveChecks, Severity severity, Boolean active) {
        return new AlertRule.RuleSpec(
                endpointId,
                condition,
                validatedThreshold(condition, threshold),
                Objects.requireNonNullElse(consecutiveChecks, 1),
                Objects.requireNonNullElse(severity, Severity.HIGH),
                Objects.requireNonNullElse(active, true));
    }

    /**
     * A threshold on a condition that ignores it is rejected rather than
     * stored, because a user who sets one believes it does something.
     */
    static int validatedThreshold(AlertCondition condition, Integer threshold) {
        int value = threshold == null ? 0 : threshold;
        if (condition.thresholdRequired() && value <= 0) {
            throw ApiException.badRequest(condition + " requires a positive threshold");
        }
        if (condition.source() != AlertSignal.Source.BURN_RATE && !condition.thresholdRequired() && value != 0) {
            throw ApiException.badRequest(condition + " does not take a threshold");
        }
        return value;
    }
}
