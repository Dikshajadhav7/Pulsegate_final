package io.pulsegate.gateway.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.web.server.authentication.ServerAuthenticationConverter;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

public class ApiKeyAuthenticationConverter implements ServerAuthenticationConverter {

    public static final String API_KEY_HEADER = "X-Api-Key";

    @Override
    public Mono<Authentication> convert(ServerWebExchange exchange) {
        String rawKey = exchange.getRequest().getHeaders().getFirst(API_KEY_HEADER);
        if (!StringUtils.hasText(rawKey)) {
            return Mono.empty();
        }
        // Only the digest leaves this method so the raw secret never reaches
        // caches, logs, or the verification call to the auth service.
        return Mono.just(ApiKeyAuthenticationToken.unverified(ApiKeyHasher.sha256Hex(rawKey.trim())));
    }
}
