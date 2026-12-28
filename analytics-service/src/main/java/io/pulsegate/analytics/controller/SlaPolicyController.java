package io.pulsegate.analytics.controller;

import java.util.List;

import io.pulsegate.analytics.dto.SlaDtos;
import io.pulsegate.analytics.service.BurnRateService;
import io.pulsegate.analytics.service.SlaPolicyService;
import io.pulsegate.common.security.CallerIdentity;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sla")
public class SlaPolicyController {

    private final SlaPolicyService policyService;
    private final BurnRateService burnRateService;

    public SlaPolicyController(SlaPolicyService policyService, BurnRateService burnRateService) {
        this.policyService = policyService;
        this.burnRateService = burnRateService;
    }

    @PostMapping("/policies")
    @ResponseStatus(HttpStatus.CREATED)
    public SlaDtos.PolicyCreated create(@Valid @RequestBody SlaDtos.CreatePolicyRequest request, CallerIdentity caller) {
        return policyService.create(request, caller);
    }

    @GetMapping("/policies")
    public List<SlaDtos.Policy> list(@RequestParam long workspaceId, CallerIdentity caller) {
        return policyService.list(workspaceId, caller);
    }

    @DeleteMapping("/policies/{policyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long policyId, CallerIdentity caller) {
        policyService.delete(policyId, caller);
    }

    @GetMapping("/burnrate")
    public SlaDtos.BurnRateStatus burnRate(@RequestParam long policyId, CallerIdentity caller) {
        return burnRateService.current(policyId, caller);
    }

    @GetMapping("/burnrate/history")
    public List<SlaDtos.BurnRatePoint> history(
            @RequestParam long policyId,
            @RequestParam(defaultValue = "24h") String period,
            CallerIdentity caller) {
        return burnRateService.history(policyId, period, caller);
    }
}
