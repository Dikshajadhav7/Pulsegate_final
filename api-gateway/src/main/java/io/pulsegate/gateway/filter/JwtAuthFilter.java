package io.pulsegate.gateway.filter;

import java.security.Principal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import io.pulsegate.gateway.security.ApiKeyAuthenticationToken;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

/**
 * Converts the credential Spring Security validated into trusted identity
 * headers for downstream services. Services sit on a private network and
 * trust these headers instead of re-validating tokens, so every inbound copy
 * of them is stripped first; otherwise a client could impersonate any user
 * by setting X-User-Id itself.
 */
@Component
public class JwtAuthFilter implements GlobalFilter, Ordered {

    public static final String USER_ID = "X-User-Id";
    public static final String USER_EMAIL = "X-User-Email";
    public static final String WORKSPACE_IDS = "X-Workspace-Ids";
    public static final String API_KEY_ID = "X-Api-Key-Id";
    public static final String AUTH_TYPE = "X-Auth-Type";

    static final String WORKSPACES_CLAIM = "wsp";
    static final String EMAIL_CLAIM = "email";

    private static final List<String> STRIPPED_HEADERS = List.of(
            USER_ID, USER_EMAIL, WORKSPACE_IDS, API_KEY_ID, AUTH_TYPE,
            HttpHeaders.AUTHORIZATION, "X-Api-Key");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return exchange.getPrincipal()
                .map(JwtAuthFilter::identityHeaders)
                .defaultIfEmpty(Map.of())
                .flatMap(identity -> chain.filter(exchange.mutate()
                        .request(request -> request.headers(headers -> {
                            STRIPPED_HEADERS.forEach(headers::remove);
                            identity.forEach(headers::set);
                        }))
                        .build()));
    }

    static Map<String, String> identityHeaders(Principal principal) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (principal instanceof JwtAuthenticationToken jwtAuthentication) {
            Jwt jwt = jwtAuthentication.getToken();
            headers.put(AUTH_TYPE, "USER");
            headers.put(USER_ID, jwt.getSubject());
            String email = jwt.getClaimAsString(EMAIL_CLAIM);
            if (email != null) {
                headers.put(USER_EMAIL, email);
            }
            headers.put(WORKSPACE_IDS, joinWorkspaceIds(jwt.getClaim(WORKSPACES_CLAIM)));
        } else if (principal instanceof ApiKeyAuthenticationToken apiKey) {
            headers.put(AUTH_TYPE, "API_KEY");
            headers.put(API_KEY_ID, String.valueOf(apiKey.keyId()));
            headers.put(WORKSPACE_IDS, String.valueOf(apiKey.workspaceId()));
        }
        return headers;
    }

    private static String joinWorkspaceIds(Object claim) {
        if (claim instanceof Collection<?> workspaceIds) {
            return workspaceIds.stream().map(String::valueOf).collect(Collectors.joining(","));
        }
        return "";
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
