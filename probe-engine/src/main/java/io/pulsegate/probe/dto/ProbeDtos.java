package io.pulsegate.probe.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.pulsegate.probe.service.ProbeOutcome;

public final class ProbeDtos {

    private ProbeDtos() {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Result(
            String status,
            Long latencyMs,
            Integer httpCode,
            Instant timestamp,
            String failureReason) {

        public static Result from(ProbeOutcome outcome) {
            return new Result(
                    outcome.status().name(),
                    outcome.latencyMs(),
                    outcome.httpCode(),
                    outcome.timestamp(),
                    outcome.failureReason());
        }
    }
}
