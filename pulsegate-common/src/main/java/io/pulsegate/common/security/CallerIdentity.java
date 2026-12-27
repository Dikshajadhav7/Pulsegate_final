package io.pulsegate.common.security;

import java.util.Set;

import io.pulsegate.common.web.ApiException;

/**
 * The authenticated caller as asserted by the API gateway. Workspace
 * membership comes from the token, so a workspace created after login is only
 * visible once the client refreshes its token.
 */
public record CallerIdentity(
        AuthType authType,
        Long userId,
        String email,
        Long apiKeyId,
        Set<Long> workspaceIds) {

    public enum AuthType {
        USER,
        API_KEY
    }

    public void requireWorkspace(long workspaceId) {
        if (!workspaceIds.contains(workspaceId)) {
            throw ApiException.forbidden("No access to workspace " + workspaceId);
        }
    }

    public long requireUserId() {
        if (authType != AuthType.USER || userId == null) {
            throw ApiException.forbidden("This operation requires a user session");
        }
        return userId;
    }
}
