package io.pulsegate.probe.controller;

import java.util.List;

import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.probe.dto.ChainDtos;
import io.pulsegate.probe.service.ChainService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/endpoints/{endpointId}/chain")
public class ChainController {

    private final ChainService chainService;

    public ChainController(ChainService chainService) {
        this.chainService = chainService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<ChainDtos.StepResponse> replace(
            @PathVariable long endpointId,
            @RequestBody @NotNull List<ChainDtos.@Valid StepRequest> steps,
            CallerIdentity caller) {
        return chainService.replace(endpointId, steps, caller);
    }

    @GetMapping
    public List<ChainDtos.StepResponse> get(@PathVariable long endpointId, CallerIdentity caller) {
        return chainService.get(endpointId, caller);
    }
}
