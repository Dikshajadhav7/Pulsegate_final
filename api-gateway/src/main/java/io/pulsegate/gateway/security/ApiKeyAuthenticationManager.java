package io.pulsegate.gateway.security;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.core.Authentication;

import reactor.core.publisher.Mono;

public class ApiKeyAuthenticationManager implements ReactiveAuthenticationManager {

    private final ApiKeyVerificationClient verificationClient;

    public ApiKeyAuthenticationManager(ApiKeyVerificationClient verificationClient) {
        this.verificationClient = verificationClient;
    }

    @Override
    public Mono<Authentication> authenticate(Authentication authentication) {
        if (!(authentication instanceof ApiKeyAuthenticationToken candidate)) {
            return Mono.empty();
        }
        return verificationClient.verify(candidate.keyHash())
                .<Authentication>map(verified -> ApiKeyAuthenticationToken.verified(
                        candidate.keyHash(), verified.keyId(), verified.workspaceId()))
                .switchIfEmpty(Mono.error(new BadCredentialsException("Invalid or expired API key")));
    }
}
