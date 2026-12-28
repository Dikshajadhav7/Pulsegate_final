package io.pulsegate.alert.dto;

import java.util.Set;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class DependencyDtos {

    private DependencyDtos() {
    }

    /** Replaces the endpoint's direct dependencies; an empty set removes them. */
    public record ReplaceRequest(
            @NotNull @Positive Long workspaceId,
            @NotNull @Size(max = 20) Set<@NotNull @Positive Long> dependsOn) {
    }

    public record Dependencies(long endpointId, Set<Long> dependsOn) {
    }
}
