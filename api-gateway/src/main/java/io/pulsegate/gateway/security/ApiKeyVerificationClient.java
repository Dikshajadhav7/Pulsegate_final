package io.pulsegate.gateway.security;

import java.time.Duration;
import java.util.Map;

import io.pulsegate.gateway.config.GatewaySecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.client.circuitbreaker.ReactiveCircuitBreaker;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.cloud.client.circuitbreaker.ReactiveCircuitBreakerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import reactor.core.publisher.Mono;

/**
 * Resolves an API key digest to its key and workspace. Results are cached in
 * Redis so the auth service is consulted at most once per key per TTL window
 * across all gateway replicas; the trade-off is that a revoked key keeps
 * working for up to one TTL.
 */
@Component
public class ApiKeyVerificationClient {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyVerificationClient.class);
    private static final String CACHE_PREFIX = "pulsegate:gateway:apikey:";
    private static final String INVALID_MARKER = "invalid";

    private final WebClient webClient;
    private final ReactiveStringRedisTemplate redisTemplate;
    private final ReactiveCircuitBreaker circuitBreaker;
    private final GatewaySecurityProperties.ApiKey properties;

    public ApiKeyVerificationClient(
            @LoadBalanced WebClient.Builder loadBalancedWebClientBuilder,
            ReactiveStringRedisTemplate redisTemplate,
            ReactiveCircuitBreakerFactory<?, ?> circuitBreakerFactory,
            GatewaySecurityProperties securityProperties) {
        this.properties = securityProperties.apiKey();
        this.webClient = loadBalancedWebClientBuilder.baseUrl(properties.verificationBaseUrl()).build();
        this.redisTemplate = redisTemplate;
        this.circuitBreaker = circuitBreakerFactory.create("api-key-verification");
    }

    public Mono<VerifiedApiKey> verify(String keyHash) {
        String cacheKey = CACHE_PREFIX + keyHash;
        return redisTemplate.opsForValue().get(cacheKey)
                .onErrorResume(exception -> {
                    log.warn("API key cache unavailable, falling through to auth service: {}", exception.getMessage());
                    return Mono.empty();
                })
                .flatMap(cached -> INVALID_MARKER.equals(cached) ? Mono.<VerifiedApiKey>empty() : Mono.just(VerifiedApiKey.decode(cached)))
                .switchIfEmpty(Mono.defer(() -> fetchAndCache(cacheKey, keyHash)));
    }

    private Mono<VerifiedApiKey> fetchAndCache(String cacheKey, String keyHash) {
        Mono<VerifiedApiKey> remoteLookup = webClient.post()
                .uri("/internal/api-keys/verify")
                .bodyValue(Map.of("keyHash", keyHash))
                .exchangeToMono(response -> {
                    if (response.statusCode().is2xxSuccessful()) {
                        return response.bodyToMono(VerifiedApiKey.class);
                    }
                    if (response.statusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                        return Mono.empty();
                    }
                    return response.createError();
                });

        return circuitBreaker.run(remoteLookup, failure -> Mono.error(
                        new AuthenticationServiceException("API key verification unavailable", failure)))
                .flatMap(verified -> cache(cacheKey, verified.encode(), properties.validCacheTtl()).thenReturn(verified))
                .switchIfEmpty(Mono.defer(() -> cache(cacheKey, INVALID_MARKER, properties.invalidCacheTtl()).then(Mono.empty())));
    }

    private Mono<Boolean> cache(String cacheKey, String value, Duration ttl) {
        return redisTemplate.opsForValue().set(cacheKey, value, ttl)
                .onErrorResume(exception -> Mono.just(false));
    }

    public record VerifiedApiKey(long keyId, long workspaceId) {

        String encode() {
            return keyId + ":" + workspaceId;
        }

        static VerifiedApiKey decode(String value) {
            int separator = value.indexOf(':');
            return new VerifiedApiKey(
                    Long.parseLong(value.substring(0, separator)),
                    Long.parseLong(value.substring(separator + 1)));
        }
    }
}
