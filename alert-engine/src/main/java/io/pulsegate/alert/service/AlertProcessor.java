package io.pulsegate.alert.service;

import io.pulsegate.alert.model.AlertSignal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Evaluation and its incident consequences commit together. If the incident
 * write fails, the breach counts roll back with it and the redelivered record
 * is evaluated afresh, instead of finding its own count already applied and
 * being ignored as stale.
 */
@Service
public class AlertProcessor {

    private final AlertEvaluationService evaluationService;
    private final IncidentService incidentService;

    public AlertProcessor(AlertEvaluationService evaluationService, IncidentService incidentService) {
        this.evaluationService = evaluationService;
        this.incidentService = incidentService;
    }

    @Transactional
    public void process(AlertSignal signal) {
        incidentService.apply(evaluationService.evaluate(signal));
    }
}
