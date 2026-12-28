package io.pulsegate.alert.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import io.pulsegate.alert.model.AlertRule;
import io.pulsegate.alert.model.AlertSignal;
import io.pulsegate.alert.repository.AlertRuleRepository;
import io.pulsegate.alert.repository.RuleStateRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AlertEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(AlertEvaluationService.class);

    private final AlertRuleRepository ruleRepository;
    private final RuleStateRepository ruleStateRepository;

    public AlertEvaluationService(AlertRuleRepository ruleRepository, RuleStateRepository ruleStateRepository) {
        this.ruleRepository = ruleRepository;
        this.ruleStateRepository = ruleStateRepository;
    }

    /**
     * Evaluates every active rule on the signal's endpoint and advances each
     * rule's breach count. Rules for which the signal is stale produce no
     * decision, which is what keeps a redelivered event from firing twice or
     * pushing a count past its threshold.
     */
    @Transactional
    public List<RuleDecision> evaluate(AlertSignal signal) {
        List<RuleDecision> decisions = new ArrayList<>();
        for (AlertRule rule : ruleRepository.findByEndpointIdAndWorkspaceIdAndActiveTrue(signal.endpointId(), signal.workspaceId())) {
            Optional<ConditionEvaluator.Verdict> verdict = ConditionEvaluator.evaluate(rule.getCondition(), rule.getThreshold(), signal);
            if (verdict.isEmpty()) {
                continue;
            }
            OptionalInt breaches = ruleStateRepository.record(rule.getId(), verdict.get().breached(), signal.observedAt());
            if (breaches.isEmpty()) {
                log.debug("Ignoring stale {} signal at {} for rule {}", signal.source(), signal.observedAt(), rule.getId());
                continue;
            }
            decisions.add(decide(rule, verdict.get(), breaches.getAsInt(), signal));
        }
        return decisions;
    }

    static RuleDecision decide(AlertRule rule, ConditionEvaluator.Verdict verdict, int consecutiveBreaches, AlertSignal signal) {
        RuleDecision.Outcome outcome;
        if (!verdict.breached()) {
            outcome = RuleDecision.Outcome.CLEAR;
        } else if (consecutiveBreaches >= rule.getConsecutiveChecks()) {
            outcome = RuleDecision.Outcome.FIRING;
        } else {
            outcome = RuleDecision.Outcome.PENDING;
        }
        return new RuleDecision(rule, outcome, verdict.reason(), consecutiveBreaches, signal);
    }

    /**
     * FIRING is reported on every breaching evaluation at or past the
     * threshold, not only the first; acting on it must therefore be
     * idempotent, which lets an incident be reopened after a manual resolve
     * while the failure persists.
     */
    public record RuleDecision(
            AlertRule rule,
            Outcome outcome,
            String reason,
            int consecutiveBreaches,
            AlertSignal signal) {

        public enum Outcome {
            FIRING,
            PENDING,
            CLEAR
        }
    }
}
