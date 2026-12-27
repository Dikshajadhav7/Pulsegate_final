package io.pulsegate.auth.model;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

@Entity
@Table(name = "workspace_members")
public class WorkspaceMember {

    @EmbeddedId
    private Id id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WorkspaceRole role;

    protected WorkspaceMember() {
    }

    public WorkspaceMember(long workspaceId, long userId, WorkspaceRole role) {
        this.id = new Id(workspaceId, userId);
        this.role = role;
    }

    public long getWorkspaceId() {
        return id.workspaceId;
    }

    public long getUserId() {
        return id.userId;
    }

    public WorkspaceRole getRole() {
        return role;
    }

    @Embeddable
    public record Id(
            @Column(name = "workspace_id") Long workspaceId,
            @Column(name = "user_id") Long userId) implements Serializable {
    }
}
