package io.pulsegate.auth.dto;

import java.time.Instant;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class ApiKeyDtos {

    private ApiKeyDtos() {
    }

    public record CreateRequest(
            @NotBlank @Size(max = 255) String name,
            @Positive @Max(365) Integer expiresInDays) {
    }

    /** The only response that ever contains the raw key; it cannot be recovered later. */
    public record Created(long keyId, String keyPrefix, String rawKey, Instant expiresAt) {
    }

    public record Summary(long id, String name, String keyPrefix, Instant createdAt, Instant expiresAt) {
    }

    public record VerifyRequest(@NotBlank @Pattern(regexp = "^[0-9a-f]{64}$") String keyHash) {
    }

    public record Verified(long keyId, long workspaceId) {
    }
}
