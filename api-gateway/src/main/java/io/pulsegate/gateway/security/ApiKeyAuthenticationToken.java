package io.pulsegate.gateway.security;

import java.util.List;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

public final class ApiKeyAuthenticationToken extends AbstractAuthenticationToken {

    public static final String AUTHORITY = "ROLE_API_KEY";

    private final String keyHash;
    private final Long keyId;
    private final Long workspaceId;

    private ApiKeyAuthenticationToken(String keyHash, Long keyId, Long workspaceId, boolean authenticated) {
        super(authenticated ? List.of(new SimpleGrantedAuthority(AUTHORITY)) : List.of());
        this.keyHash = keyHash;
        this.keyId = keyId;
        this.workspaceId = workspaceId;
        setAuthenticated(authenticated);
    }

    public static ApiKeyAuthenticationToken unverified(String keyHash) {
        return new ApiKeyAuthenticationToken(keyHash, null, null, false);
    }

    public static ApiKeyAuthenticationToken verified(String keyHash, long keyId, long workspaceId) {
        return new ApiKeyAuthenticationToken(keyHash, keyId, workspaceId, true);
    }

    public String keyHash() {
        return keyHash;
    }

    public Long keyId() {
        return keyId;
    }

    public Long workspaceId() {
        return workspaceId;
    }

    @Override
    public Object getCredentials() {
        return keyHash;
    }

    @Override
    public Object getPrincipal() {
        return keyId;
    }

    @Override
    public String getName() {
        return String.valueOf(keyId);
    }
}
