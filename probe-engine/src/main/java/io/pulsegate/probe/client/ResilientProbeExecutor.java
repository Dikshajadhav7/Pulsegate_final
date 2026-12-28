package io.pulsegate.probe.client;

import java.net.ConnectException;
import java.util.concurrent.Callable;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.pulsegate.probe.config.ProbeProperties;
import org.springframework.stereotype.Component;

/**
 * Wraps each target in its own breaker and retry. The registries are private
 * rather than the Spring-managed ones because those are bound to Micrometer,
 * and one metric series per monitored endpoint would explode Prometheus
 * cardinality.
 *
 * <p>Only connection-level failures are retried: a refused connection is
 * often a transient blip, whereas a timeout or a 5xx is exactly the signal a
 * health check exists to report.
 */
@Component
public class ResilientProbeExecutor {

    private static final String NAME_PREFIX = "probe-target-";

    private final HttpProbeClient httpProbeClient;
    private final CircuitBreakerRegistry circuitBreakers;
    private final RetryRegistry retries;

    public ResilientProbeExecutor(HttpProbeClient httpProbeClient, ProbeProperties properties) {
        this.httpProbeClient = httpProbeClient;
        ProbeProperties.Target target = properties.target();
        this.circuitBreakers = CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(target.slidingWindowSize())
                .minimumNumberOfCalls(target.minimumNumberOfCalls())
                .failureRateThreshold(target.failureRateThreshold())
                .waitDurationInOpenState(target.openStateDuration())
                .permittedNumberOfCallsInHalfOpenState(1)
                .build());
        this.retries = RetryRegistry.of(RetryConfig.custom()
                .maxAttempts(target.maxAttempts())
                .intervalFunction(IntervalFunction.ofExponentialBackoff(target.retryBackoff(), 2.0))
                .retryExceptions(ConnectException.class)
                .build());
    }

    public static String endpointKey(long endpointId) {
        return NAME_PREFIX + endpointId;
    }

    public static String chainStepKey(long endpointId, int stepOrder) {
        return NAME_PREFIX + endpointId + "-step-" + stepOrder;
    }

    public ProbeResponse execute(String targetKey, ProbeRequest request) throws Exception {
        CircuitBreaker circuitBreaker = circuitBreakers.circuitBreaker(targetKey);
        Retry retry = retries.retry(targetKey);
        Callable<ProbeResponse> guarded = CircuitBreaker.decorateCallable(circuitBreaker, () -> httpProbeClient.execute(request));
        return Retry.decorateCallable(retry, guarded).call();
    }

    public void forget(long endpointId) {
        String endpointName = endpointKey(endpointId);
        String stepPrefix = endpointName + "-step-";
        circuitBreakers.getAllCircuitBreakers().stream()
                .map(CircuitBreaker::getName)
                .filter(name -> name.equals(endpointName) || name.startsWith(stepPrefix))
                .toList()
                .forEach(circuitBreakers::remove);
        retries.getAllRetries().stream()
                .map(Retry::getName)
                .filter(name -> name.equals(endpointName) || name.startsWith(stepPrefix))
                .toList()
                .forEach(retries::remove);
    }
}
