package io.pulsegate.alert.controller;

import java.util.List;
import java.util.Set;

import io.pulsegate.alert.dto.DependencyDtos;
import io.pulsegate.alert.service.CascadingFailureService;
import io.pulsegate.common.security.CallerIdentity;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dependencies")
public class DependencyController {

    private final CascadingFailureService cascadingFailureService;

    public DependencyController(CascadingFailureService cascadingFailureService) {
        this.cascadingFailureService = cascadingFailureService;
    }

    @GetMapping
    public List<DependencyDtos.Dependencies> graph(@RequestParam long workspaceId, CallerIdentity caller) {
        return cascadingFailureService.graph(workspaceId, caller);
    }

    @PutMapping("/{endpointId}")
    public DependencyDtos.Dependencies replace(
            @PathVariable long endpointId, @Valid @RequestBody DependencyDtos.ReplaceRequest request, CallerIdentity caller) {
        return cascadingFailureService.replace(request.workspaceId(), endpointId, request.dependsOn(), caller);
    }

    @DeleteMapping("/{endpointId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable long endpointId, @RequestParam long workspaceId, CallerIdentity caller) {
        cascadingFailureService.replace(workspaceId, endpointId, Set.of(), caller);
    }
}
