package io.pulsegate.probe.dto;

import java.time.Instant;
import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class EndpointDtos {

    public static final String HTTP_METHOD_PATTERN = "^(GET|HEAD|POST|PUT|PATCH|DELETE|OPTIONS)$";
    public static final String HTTP_URL_PATTERN = "^https?://[^\\s]+$";

    private EndpointDtos() {
    }

    public record CreateRequest(
            @NotNull @Positive Long workspaceId,
            @NotBlank @Size(max = 255) String name,
            @NotBlank @Size(max = 2048) @Pattern(regexp = HTTP_URL_PATTERN, message = "must be an http or https URL") String url,
            @Pattern(regexp = HTTP_METHOD_PATTERN) String method,
            @Min(1) @Max(1440) Integer frequencyMinutes,
            @Size(max = 32) Map<@NotBlank @Size(max = 256) String, @Size(max = 4096) String> headers,
            @Min(100) @Max(599) Integer expectedStatus,
            @Size(max = 2048) String extractor) {
    }

    /** Full replacement of the mutable fields; an endpoint never changes workspace. */
    public record UpdateRequest(
            @NotBlank @Size(max = 255) String name,
            @NotBlank @Size(max = 2048) @Pattern(regexp = HTTP_URL_PATTERN, message = "must be an http or https URL") String url,
            @Pattern(regexp = HTTP_METHOD_PATTERN) String method,
            @Min(1) @Max(1440) Integer frequencyMinutes,
            @Size(max = 32) Map<@NotBlank @Size(max = 256) String, @Size(max = 4096) String> headers,
            @Min(100) @Max(599) Integer expectedStatus,
            @Size(max = 2048) String extractor) {
    }

    public record Created(long endpointId) {
    }

    public record Response(
            long id,
            long workspaceId,
            String name,
            String url,
            String method,
            int frequencyMinutes,
            Map<String, String> headers,
            int expectedStatus,
            String extractor,
            Instant createdAt,
            Instant nextRunAt) {
    }
}
