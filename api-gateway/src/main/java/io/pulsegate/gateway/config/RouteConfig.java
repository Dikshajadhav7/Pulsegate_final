package io.pulsegate.gateway.config;

import java.net.InetSocketAddress;

import io.pulsegate.gateway.security.ApiKeyAuthenticationToken;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.BooleanSpec;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.cloud.gateway.route.builder.UriSpec;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

import reactor.core.publisher.Mono;

@Configuration
public class RouteConfig {

    @Bean
    RouteLocator pulsegateRoutes(RouteLocatorBuilder builder, RedisRateLimiter rateLimiter, KeyResolver keyResolver) {
        return builder.routes()
                .route("auth-service", route -> rateLimited(
                        route.path("/api/auth/**", "/api/workspaces/**"), rateLimiter, keyResolver)
                        .uri("lb://auth-service"))
                .route("probe-engine", route -> rateLimited(
                        route.path("/api/endpoints/**"), rateLimiter, keyResolver)
                        .uri("lb://probe-engine"))
                .route("analytics-service", route -> rateLimited(
                        route.path("/api/analytics/**", "/api/sla/**"), rateLimiter, keyResolver)
                        .uri("lb://analytics-service"))
                .route("alert-engine", route -> rateLimited(
                        route.path("/api/alerts/**", "/api/incidents/**", "/api/dependencies/**"), rateLimiter, keyResolver)
                        .uri("lb://alert-engine"))
                .build();
    }

    private static UriSpec rateLimited(BooleanSpec route, RedisRateLimiter rateLimiter, KeyResolver keyResolver) {
        return route.filters(filters -> filters.requestRateLimiter(config -> config
                .setRateLimiter(rateLimiter)
                .setKeyResolver(keyResolver)));
    }

    @Bean
    RedisRateLimiter redisRateLimiter(
            @Value("${pulsegate.rate-limit.replenish-rate:20}") int replenishRate,
            @Value("${pulsegate.rate-limit.burst-capacity:40}") int burstCapacity) {
        return new RedisRateLimiter(replenishRate, burstCapacity, 1);
    }

    /**
     * Buckets are keyed by credential, not by IP, so a customer running many
     * CI agents behind one NAT gets the same budget as one running a single
     * agent. Anonymous traffic (login, registration) falls back to client IP.
     */
    @Bean
    KeyResolver credentialKeyResolver(@Value("${pulsegate.rate-limit.trusted-proxies:1}") int trustedProxies) {
        XForwardedRemoteAddressResolver addressResolver = XForwardedRemoteAddressResolver.maxTrustedIndex(trustedProxies);
        return exchange -> exchange.getPrincipal()
                .map(principal -> principal instanceof ApiKeyAuthenticationToken apiKey
                        ? "apikey:" + apiKey.keyId()
                        : "user:" + principal.getName())
                .switchIfEmpty(Mono.fromSupplier(() -> {
                    InetSocketAddress address = addressResolver.resolve(exchange);
                    return "ip:" + (address == null ? "unknown" : address.getHostString());
                }));
    }

    @Bean
    @LoadBalanced
    WebClient.Builder loadBalancedWebClientBuilder() {
        return WebClient.builder();
    }
}
