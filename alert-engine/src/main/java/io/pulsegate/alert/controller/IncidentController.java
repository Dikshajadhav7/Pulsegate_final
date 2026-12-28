package io.pulsegate.alert.controller;

import java.util.List;

import io.pulsegate.alert.dto.IncidentDtos;
import io.pulsegate.alert.model.Incident;
import io.pulsegate.alert.service.IncidentService;
import io.pulsegate.common.security.CallerIdentity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private final IncidentService incidentService;

    public IncidentController(IncidentService incidentService) {
        this.incidentService = incidentService;
    }

    @GetMapping
    public List<IncidentDtos.Summary> list(
            @RequestParam long workspaceId,
            @RequestParam(required = false) Incident.Status status,
            @RequestParam(defaultValue = "50") int limit,
            CallerIdentity caller) {
        return incidentService.list(workspaceId, status, limit, caller);
    }

    @GetMapping("/{incidentId}")
    public IncidentDtos.Detail get(@PathVariable long incidentId, CallerIdentity caller) {
        return incidentService.get(incidentId, caller);
    }

    @PatchMapping("/{incidentId}/resolve")
    public IncidentDtos.Summary resolve(@PathVariable long incidentId, CallerIdentity caller) {
        return incidentService.resolveManually(incidentId, caller);
    }
}
