package io.pulsegate.probe.client;

import java.util.Map;

public record ProbeRequest(String url, String method, Map<String, String> headers) {

    public ProbeRequest {
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }
}
