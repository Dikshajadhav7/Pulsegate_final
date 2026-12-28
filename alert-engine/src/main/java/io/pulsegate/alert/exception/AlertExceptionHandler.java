package io.pulsegate.alert.exception;

import java.time.Instant;
import java.util.List;

import io.pulsegate.common.web.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AlertExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(AlertExceptionHandler.class);

    /**
     * The dependency graph lives only in Redis, so an outage makes the
     * dependency API unavailable rather than broken; clients may retry.
     */
    @ExceptionHandler({RedisConnectionFailureException.class, RedisSystemException.class})
    ResponseEntity<ErrorResponse> handleRedisUnavailable(RuntimeException exception, HttpServletRequest request) {
        log.warn("Dependency graph unavailable for {}: {}", request.getRequestURI(), exception.getMessage());
        HttpStatus status = HttpStatus.SERVICE_UNAVAILABLE;
        ErrorResponse body = new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(),
                "Dependency graph is temporarily unavailable", request.getRequestURI(), List.of());
        return ResponseEntity.status(status).header(HttpHeaders.RETRY_AFTER, "5").body(body);
    }
}
