package io.pulsegate.auth.controller;

import java.util.List;

import io.pulsegate.auth.dto.ApiKeyDtos;
import io.pulsegate.auth.dto.CreateWorkspaceRequest;
import io.pulsegate.auth.dto.WorkspaceResponses;
import io.pulsegate.auth.service.ApiKeyService;
import io.pulsegate.auth.service.WorkspaceService;
import io.pulsegate.common.security.CallerIdentity;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workspaces")
public class WorkspaceController {

    private final WorkspaceService workspaceService;
    private final ApiKeyService apiKeyService;

    public WorkspaceController(WorkspaceService workspaceService, ApiKeyService apiKeyService) {
        this.workspaceService = workspaceService;
        this.apiKeyService = apiKeyService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WorkspaceResponses.Created create(@Valid @RequestBody CreateWorkspaceRequest request, CallerIdentity caller) {
        return new WorkspaceResponses.Created(workspaceService.create(request.name(), caller.requireUserId()));
    }

    @GetMapping
    public List<WorkspaceResponses.Summary> list(CallerIdentity caller) {
        return workspaceService.listForUser(caller.requireUserId());
    }

    @GetMapping("/{workspaceId}/members")
    public List<WorkspaceResponses.Member> members(@PathVariable long workspaceId, CallerIdentity caller) {
        workspaceService.requireRole(workspaceId, caller.requireUserId());
        return workspaceService.members(workspaceId);
    }

    @PostMapping("/{workspaceId}/keys")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiKeyDtos.Created createKey(
            @PathVariable long workspaceId,
            @Valid @RequestBody ApiKeyDtos.CreateRequest request,
            CallerIdentity caller) {
        return apiKeyService.create(workspaceId, caller.requireUserId(), request.name(), request.expiresInDays());
    }

    @GetMapping("/{workspaceId}/keys")
    public List<ApiKeyDtos.Summary> listKeys(@PathVariable long workspaceId, CallerIdentity caller) {
        return apiKeyService.list(workspaceId, caller.requireUserId());
    }

    @DeleteMapping("/{workspaceId}/keys/{keyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteKey(@PathVariable long workspaceId, @PathVariable long keyId, CallerIdentity caller) {
        apiKeyService.delete(workspaceId, keyId, caller.requireUserId());
    }
}
