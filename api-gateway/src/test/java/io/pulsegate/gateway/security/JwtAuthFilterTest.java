package io.pulsegate.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import io.pulsegate.gateway.filter.JwtAuthFilter;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

class JwtAuthFilterTest {

    private final JwtAuthFilter filter = new JwtAuthFilter();

    @Test
    void replacesSpoofedIdentityHeadersWithJwtClaims() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("42")
                .claim("email", "ops@example.com")
                .claim("wsp", List.of(3, 7))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.builder(MockServerHttpRequest.get("/api/endpoints")
                        .header(JwtAuthFilter.USER_ID, "1")
                        .header(JwtAuthFilter.WORKSPACE_IDS, "1,2,3,4")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token"))
                .principal(new JwtAuthenticationToken(jwt))
                .build();

        HttpHeaders forwarded = forward(exchange);

        assertThat(forwarded.getFirst(JwtAuthFilter.USER_ID)).isEqualTo("42");
        assertThat(forwarded.getFirst(JwtAuthFilter.USER_EMAIL)).isEqualTo("ops@example.com");
        assertThat(forwarded.getFirst(JwtAuthFilter.WORKSPACE_IDS)).isEqualTo("3,7");
        assertThat(forwarded.getFirst(JwtAuthFilter.AUTH_TYPE)).isEqualTo("USER");
        assertThat(forwarded.containsKey(HttpHeaders.AUTHORIZATION)).isFalse();
    }

    @Test
    void scopesApiKeyRequestsToTheKeysWorkspace() {
        MockServerWebExchange exchange = MockServerWebExchange.builder(MockServerHttpRequest.get("/api/endpoints")
                        .header("X-Api-Key", "pg_secret"))
                .principal(ApiKeyAuthenticationToken.verified("hash", 9L, 5L))
                .build();

        HttpHeaders forwarded = forward(exchange);

        assertThat(forwarded.getFirst(JwtAuthFilter.WORKSPACE_IDS)).isEqualTo("5");
        assertThat(forwarded.getFirst(JwtAuthFilter.API_KEY_ID)).isEqualTo("9");
        assertThat(forwarded.getFirst(JwtAuthFilter.AUTH_TYPE)).isEqualTo("API_KEY");
        assertThat(forwarded.containsKey(JwtAuthFilter.USER_ID)).isFalse();
        assertThat(forwarded.containsKey("X-Api-Key")).isFalse();
    }

    @Test
    void stripsIdentityHeadersFromAnonymousRequests() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/auth/login")
                .header(JwtAuthFilter.USER_ID, "1")
                .header(JwtAuthFilter.WORKSPACE_IDS, "1"));

        HttpHeaders forwarded = forward(exchange);

        assertThat(forwarded.containsKey(JwtAuthFilter.USER_ID)).isFalse();
        assertThat(forwarded.containsKey(JwtAuthFilter.WORKSPACE_IDS)).isFalse();
    }

    private HttpHeaders forward(MockServerWebExchange exchange) {
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();
        filter.filter(exchange, mutated -> {
            captured.set(mutated);
            return Mono.empty();
        }).block();
        return captured.get().getRequest().getHeaders();
    }
}
