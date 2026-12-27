package io.pulsegate.auth.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Key locations accept any Spring resource URI, typically file: paths to a
 * Kubernetes secret mount. When both are absent an ephemeral key pair is
 * generated, which is only acceptable for a single local instance.
 */
@ConfigurationProperties(prefix = "pulsegate.jwt")
public record JwtProperties(
        @DefaultValue("pulsegate-auth") String issuer,
        @DefaultValue("1h") Duration accessTokenTtl,
        String privateKeyLocation,
        String publicKeyLocation,
        @DefaultValue("pulsegate-signing-key") String keyId) {
}
