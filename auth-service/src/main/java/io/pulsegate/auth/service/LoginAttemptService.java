package io.pulsegate.auth.service;

import java.time.Duration;
import java.util.Optional;

import io.pulsegate.auth.config.LoginProtectionProperties;
import io.pulsegate.auth.exception.TooManyLoginAttemptsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Fixed-window failure counters in Redis, shared by every auth replica.
 * Counting per email stops targeted guessing against one account; counting
 * per IP stops credential stuffing that rotates through many accounts.
 *
 * <p>If Redis is unreachable the check fails open: locking every user out of
 * login is a worse outcome than briefly losing throttling.
 */
@Service
public class LoginAttemptService {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptService.class);
    private static final String EMAIL_KEY = "pulsegate:auth:login-failures:email:";
    private static final String IP_KEY = "pulsegate:auth:login-failures:ip:";

    private final StringRedisTemplate redisTemplate;
    private final LoginProtectionProperties properties;

    public LoginAttemptService(StringRedisTemplate redisTemplate, LoginProtectionProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    public void assertAllowed(String email, String clientIp) {
        Optional<Duration> emailBlock = blockedFor(EMAIL_KEY + email, properties.maxFailuresPerEmail());
        Optional<Duration> ipBlock = blockedFor(IP_KEY + clientIp, properties.maxFailuresPerIp());
        emailBlock.or(() -> ipBlock).ifPresent(retryAfter -> {
            throw new TooManyLoginAttemptsException(retryAfter);
        });
    }

    public void recordFailure(String email, String clientIp) {
        increment(EMAIL_KEY + email);
        increment(IP_KEY + clientIp);
    }

    public void recordSuccess(String email) {
        try {
            redisTemplate.delete(EMAIL_KEY + email);
        } catch (DataAccessException exception) {
            log.warn("Could not clear login failures: {}", exception.getMessage());
        }
    }

    private Optional<Duration> blockedFor(String key, int maxFailures) {
        try {
            String failures = redisTemplate.opsForValue().get(key);
            if (failures == null || Long.parseLong(failures) < maxFailures) {
                return Optional.empty();
            }
            Long ttlSeconds = redisTemplate.getExpire(key);
            if (ttlSeconds == null || ttlSeconds <= 0) {
                // INCR and EXPIRE are separate commands; a crash between them
                // would otherwise leave a counter that never expires.
                redisTemplate.expire(key, properties.window());
                return Optional.of(properties.window());
            }
            return Optional.of(Duration.ofSeconds(ttlSeconds));
        } catch (DataAccessException exception) {
            log.warn("Login throttling unavailable, allowing attempt: {}", exception.getMessage());
            return Optional.empty();
        }
    }

    private void increment(String key) {
        try {
            Long failures = redisTemplate.opsForValue().increment(key);
            if (failures != null && failures == 1L) {
                redisTemplate.expire(key, properties.window());
            }
        } catch (DataAccessException exception) {
            log.warn("Could not record login failure: {}", exception.getMessage());
        }
    }
}
