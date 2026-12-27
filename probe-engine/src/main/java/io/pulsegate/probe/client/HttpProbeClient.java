package io.pulsegate.probe.client;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import io.pulsegate.probe.config.ProbeProperties;
import org.springframework.stereotype.Component;

@Component
public class HttpProbeClient {

    private final HttpClient httpClient;
    private final TargetAddressGuard targetAddressGuard;
    private final ProbeProperties properties;

    public HttpProbeClient(HttpClient probeHttpClient, TargetAddressGuard targetAddressGuard, ProbeProperties properties) {
        this.httpClient = probeHttpClient;
        this.targetAddressGuard = targetAddressGuard;
        this.properties = properties;
    }

    public ProbeResponse execute(ProbeRequest request) throws IOException, InterruptedException {
        URI uri = URI.create(request.url());
        targetAddressGuard.check(uri);

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(properties.requestTimeout())
                .method(request.method(), HttpRequest.BodyPublishers.noBody())
                .header("User-Agent", properties.userAgent());
        try {
            request.headers().forEach(builder::setHeader);
        } catch (IllegalArgumentException exception) {
            throw new BlockedTargetException("Header not permitted: " + exception.getMessage());
        }

        long startedNanos = System.nanoTime();
        HttpResponse<InputStream> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
        byte[] body;
        try (InputStream stream = response.body()) {
            body = stream.readNBytes((int) properties.maxBodySize().toBytes());
        }
        long latencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);

        // Content-Length reports the real size even when the body was
        // truncated; chunked responses fall back to what was actually read.
        int responseSize = response.headers().firstValueAsLong("Content-Length")
                .stream().mapToInt(length -> (int) Math.min(length, Integer.MAX_VALUE))
                .findFirst()
                .orElse(body.length);

        return new ProbeResponse(
                response.statusCode(),
                latencyMs,
                responseSize,
                new String(body, StandardCharsets.UTF_8),
                response.headers());
    }
}
