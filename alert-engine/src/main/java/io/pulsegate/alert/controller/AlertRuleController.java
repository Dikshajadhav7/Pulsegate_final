package io.pulsegate.alert.controller;

import java.util.List;

import io.pulsegate.alert.dto.AlertRuleDtos;
import io.pulsegate.alert.service.AlertRuleService;
import io.pulsegate.common.security.CallerIdentity;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/alerts/rules")
public class AlertRuleController {

    private final AlertRuleService ruleService;

    public AlertRuleController(AlertRuleService ruleService) {
        this.ruleService = ruleService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AlertRuleDtos.RuleCreated create(@Valid @RequestBody AlertRuleDtos.CreateRequest request, CallerIdentity caller) {
        return ruleService.create(request, caller);
    }

    @GetMapping
    public List<AlertRuleDtos.Rule> list(@RequestParam long workspaceId, CallerIdentity caller) {
        return ruleService.list(workspaceId, caller);
    }

    @GetMapping("/{ruleId}")
    public AlertRuleDtos.Rule get(@PathVariable long ruleId, CallerIdentity caller) {
        return ruleService.get(ruleId, caller);
    }

    @PutMapping("/{ruleId}")
    public AlertRuleDtos.Rule update(
            @PathVariable long ruleId, @Valid @RequestBody AlertRuleDtos.UpdateRequest request, CallerIdentity caller) {
        return ruleService.update(ruleId, request, caller);
    }

    @DeleteMapping("/{ruleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long ruleId, CallerIdentity caller) {
        ruleService.delete(ruleId, caller);
    }

    /** Takes the caller only so the route stays behind authentication like the rest. */
    @PostMapping("/test")
    public AlertRuleDtos.TestResult test(@Valid @RequestBody AlertRuleDtos.TestRequest request, CallerIdentity caller) {
        return ruleService.test(request);
    }
}
