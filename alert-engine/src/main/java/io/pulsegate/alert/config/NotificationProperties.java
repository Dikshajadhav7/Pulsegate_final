package io.pulsegate.alert.config;

import java.time.Duration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param consoleUrl   base URL of the web console, for links in emails
 * @param directoryUrl base URL of the auth service's internal API; a service
 *                     name is resolved through the load balancer
 */
@Validated
@ConfigurationProperties(prefix = "pulsegate.notifications")
public record NotificationProperties(
        @NotNull @Valid EmailChannel email,
        @NotBlank String consoleUrl,
        @NotBlank String directoryUrl,
        @NotNull Duration directoryTimeout) {

    public record EmailChannel(boolean enabled, @NotBlank @Email String from, boolean sendResolved) {
    }
}
