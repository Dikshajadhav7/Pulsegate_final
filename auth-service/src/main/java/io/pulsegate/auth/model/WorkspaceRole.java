package io.pulsegate.auth.model;

public enum WorkspaceRole {
    OWNER,
    ADMIN,
    MEMBER;

    public boolean canManageKeys() {
        return this == OWNER || this == ADMIN;
    }
}
