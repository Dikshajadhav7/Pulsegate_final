package io.pulsegate.auth.dto;

import io.pulsegate.auth.model.WorkspaceRole;

public final class WorkspaceResponses {

    private WorkspaceResponses() {
    }

    public record Created(long workspaceId) {
    }

    public record Summary(long id, String name, WorkspaceRole role) {
    }

    public record Member(long userId, String email, WorkspaceRole role) {
    }
}
