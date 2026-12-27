package io.pulsegate.probe.client;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

import io.pulsegate.probe.config.ProbeProperties;
import org.springframework.stereotype.Component;

/**
 * Prevents tenants from turning the probe engine into an SSRF proxy against
 * cluster-internal services or cloud metadata endpoints.
 *
 * <p>The check resolves the host separately from the HTTP client, so a DNS
 * record that changes between the two lookups could still slip through.
 * Closing that gap fully needs an egress proxy or network policy; this guard
 * stops the casual and accidental cases.
 */
@Component
public class TargetAddressGuard {

    private final boolean allowPrivateTargets;

    public TargetAddressGuard(ProbeProperties properties) {
        this.allowPrivateTargets = properties.allowPrivateTargets();
    }

    public void check(URI uri) throws BlockedTargetException, UnknownHostException {
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new BlockedTargetException("Unsupported scheme: " + scheme);
        }
        if (uri.getHost() == null) {
            throw new BlockedTargetException("URL has no host");
        }
        if (allowPrivateTargets) {
            return;
        }
        for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
            if (isInternal(address)) {
                throw new BlockedTargetException("Target resolves to a non-public address");
            }
        }
    }

    static boolean isInternal(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] octets = address.getAddress();
        if (address instanceof Inet6Address) {
            // fc00::/7 unique local addresses are IPv6's private ranges but are
            // not covered by isSiteLocalAddress, which only knows fec0::/10.
            return (octets[0] & 0xFE) == 0xFC;
        }
        // 100.64.0.0/10 carrier-grade NAT, used for pod networks by some CNIs.
        return (octets[0] & 0xFF) == 100 && (octets[1] & 0xC0) == 64;
    }
}
