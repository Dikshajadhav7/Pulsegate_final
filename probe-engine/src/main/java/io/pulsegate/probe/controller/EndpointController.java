package io.pulsegate.probe.controller;

import java.util.List;

import io.pulsegate.common.security.CallerIdentity;
import io.pulsegate.probe.dto.EndpointDtos;
import io.pulsegate.probe.dto.ProbeDtos;
import io.pulsegate.probe.service.EndpointService;
import io.pulsegate.probe.service.ProbeService;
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
@RequestMapping("/api/endpoints")
public class EndpointController {

    private final EndpointService endpointService;
    private final ProbeService probeService;

    public EndpointController(EndpointService endpointService, ProbeService probeService) {
        this.endpointService = endpointService;
        this.probeService = probeService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EndpointDtos.Created create(@Valid @RequestBody EndpointDtos.CreateRequest request, CallerIdentity caller) {
        return new EndpointDtos.Created(endpointService.create(request, caller));
    }

    @GetMapping
    public List<EndpointDtos.Response> list(@RequestParam long workspaceId, CallerIdentity caller) {
        return endpointService.list(workspaceId, caller);
    }

    @GetMapping("/{endpointId}")
    public EndpointDtos.Response get(@PathVariable long endpointId, CallerIdentity caller) {
        return endpointService.get(endpointId, caller);
    }

    @PutMapping("/{endpointId}")
    public EndpointDtos.Response update(
            @PathVariable long endpointId,
            @Valid @RequestBody EndpointDtos.UpdateRequest request,
            CallerIdentity caller) {
        return endpointService.update(endpointId, request, caller);
    }

    @DeleteMapping("/{endpointId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long endpointId, CallerIdentity caller) {
        endpointService.delete(endpointId, caller);
    }

    @PostMapping("/{endpointId}/probe")
    public ProbeDtos.Result probe(@PathVariable long endpointId, CallerIdentity caller) {
        return ProbeDtos.Result.from(probeService.runManual(endpointId, caller));
    }
}
