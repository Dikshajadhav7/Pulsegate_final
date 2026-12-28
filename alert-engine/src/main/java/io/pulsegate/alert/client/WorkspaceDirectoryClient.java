package io.pulsegate.alert.client;

import java.util.List;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.pulsegate.alert.config.NotificationProperties;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Looks up who to notify. Membership is read at send time rather than
 * cached, so someone removed from a workspace stops receiving its alerts
 * immediately.
 */
@Component
public class WorkspaceDirectoryClient {

    private static final ParameterizedTypeReference<List<Member>> MEMBERS = new ParameterizedTypeReference<>() {
    };

    private final RestClient restClient;

    public WorkspaceDirectoryClient(RestClient.Builder loadBalancedRestClientBuilder, NotificationProperties properties) {
        this.restClient = loadBalancedRestClientBuilder.baseUrl(properties.directoryUrl()).build();
    }

    @Retry(name = "auth-service")
    @CircuitBreaker(name = "auth-service")
    public List<Member> members(long workspaceId) {
        List<Member> members = restClient.get()
                .uri("/internal/workspaces/{workspaceId}/members", workspaceId)
                .retrieve()
                .body(MEMBERS);
        return members == null ? List.of() : members;
    }

    public record Member(long userId, String email, String role) {
    }
}
