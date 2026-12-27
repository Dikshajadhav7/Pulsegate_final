package io.pulsegate.auth.controller;

import java.util.List;

import io.pulsegate.auth.dto.ApiKeyDtos;
import io.pulsegate.auth.dto.WorkspaceResponses;
import io.pulsegate.auth.service.ApiKeyService;
import io.pulsegate.auth.service.WorkspaceService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service endpoints. The gateway has no route to /internal, and in
 * Kubernetes a NetworkPolicy limits callers to the gateway and alert engine.
 */
@RestController
@RequestMapping("/internal")
public class InternalController {

    private final ApiKeyService apiKeyService;
    private final WorkspaceService workspaceService;

    public InternalController(ApiKeyService apiKeyService, WorkspaceService workspaceService) {
        this.apiKeyService = apiKeyService;
        this.workspaceService = workspaceService;
    }

    @PostMapping("/api-keys/verify")
    public ResponseEntity<ApiKeyDtos.Verified> verifyApiKey(@Valid @RequestBody ApiKeyDtos.VerifyRequest request) {
        return ResponseEntity.of(apiKeyService.verify(request.keyHash()));
    }

    @GetMapping("/workspaces/{workspaceId}/members")
    public List<WorkspaceResponses.Member> members(@PathVariable long workspaceId) {
        return workspaceService.members(workspaceId);
    }
}
