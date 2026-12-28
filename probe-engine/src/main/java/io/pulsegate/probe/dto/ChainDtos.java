package io.pulsegate.probe.dto;

import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class ChainDtos {

    /**
     * Step URLs may contain {{placeholders}}, so they are checked only for an
     * http(s) scheme here; the rendered URL is validated when the step runs.
     */
    static final String TEMPLATED_URL_PATTERN = "^https?://\\S+$";

    private ChainDtos() {
    }

    public record StepRequest(
            @NotNull @Positive @Max(50) Integer stepOrder,
            @NotBlank @Size(max = 2048) @Pattern(regexp = TEMPLATED_URL_PATTERN, message = "must be an http or https URL") String url,
            @Pattern(regexp = EndpointDtos.HTTP_METHOD_PATTERN) String method,
            @Size(max = 2048) String extractor,
            @Size(max = 32) Map<@NotBlank @Size(max = 256) String, @Size(max = 4096) String> headers,
            @Min(100) @Max(599) Integer expectedStatus) {
    }

    public record StepResponse(
            long id,
            int stepOrder,
            String url,
            String method,
            String extractor,
            Map<String, String> headers,
            int expectedStatus) {
    }
}
