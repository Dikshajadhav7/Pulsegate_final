package io.pulsegate.auth.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "pulsegate.login-protection")
public record LoginProtectionProperties(
        @DefaultValue("10") int maxFailuresPerEmail,
        @DefaultValue("10") int maxFailuresPerIp,
        @DefaultValue("1m") Duration window) {
}
