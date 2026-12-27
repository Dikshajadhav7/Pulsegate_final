package io.pulsegate.probe.config;

import java.net.http.HttpClient;
import java.util.concurrent.Executors;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class HttpClientConfig {

    /**
     * Redirects are never followed: a public URL redirecting to an internal
     * address would otherwise bypass TargetAddressGuard. A 3xx is reported as
     * the probe result, and endpoints that intentionally redirect can set
     * expectedStatus accordingly.
     */
    @Bean
    HttpClient probeHttpClient(ProbeProperties properties) {
        return HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .executor(Executors.newVirtualThreadPerTaskExecutor())
                .build();
    }
}
