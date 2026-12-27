package io.pulsegate.probe.client;

import java.net.http.HttpHeaders;

/**
 * @param body the response body truncated to the configured maximum; enough
 *             for JSONPath extraction without buffering arbitrarily large
 *             payloads from targets we do not control
 */
public record ProbeResponse(int statusCode, long latencyMs, int responseSize, String body, HttpHeaders headers) {
}
