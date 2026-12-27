package io.pulsegate.gateway.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "pulsegate.security")
public record GatewaySecurityProperties(
        Jwt jwt,
        ApiKey apiKey) {

    public record Jwt(
            String jwkSetUri,
            @DefaultValue("pulsegate-auth") String issuer) {
    }

    public record ApiKey(
            @DefaultValue("lb://auth-service") String verificationBaseUrl,
            @DefaultValue("60s") Duration validCacheTtl,
            @DefaultValue("30s") Duration invalidCacheTtl) {
    }
}
