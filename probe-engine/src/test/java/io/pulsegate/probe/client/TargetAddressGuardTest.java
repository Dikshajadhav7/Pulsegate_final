package io.pulsegate.probe.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

import io.pulsegate.probe.config.ProbeProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TargetAddressGuardTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "127.0.0.1", "10.1.2.3", "172.16.0.9", "192.168.1.1", "169.254.169.254",
            "100.64.0.1", "0.0.0.0", "::1", "fd00::1", "fe80::1"
    })
    void treatsPrivateAndMetadataAddressesAsInternal(String literal) throws UnknownHostException {
        assertThat(TargetAddressGuard.isInternal(InetAddress.getByName(literal))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"93.184.215.14", "8.8.8.8", "100.128.0.1", "2606:4700::1111"})
    void treatsPublicAddressesAsExternal(String literal) throws UnknownHostException {
        assertThat(TargetAddressGuard.isInternal(InetAddress.getByName(literal))).isFalse();
    }

    @Test
    void blocksLoopbackTargetsByDefault() {
        TargetAddressGuard guard = new TargetAddressGuard(properties(false));

        assertThatThrownBy(() -> guard.check(URI.create("http://127.0.0.1:8081/internal/api-keys/verify")))
                .isInstanceOf(BlockedTargetException.class);
    }

    @Test
    void permitsPrivateTargetsWhenExplicitlyAllowed() throws Exception {
        new TargetAddressGuard(properties(true)).check(URI.create("http://127.0.0.1:8081/health"));
    }

    @Test
    void rejectsNonHttpSchemesEvenWhenPrivateTargetsAreAllowed() {
        TargetAddressGuard guard = new TargetAddressGuard(properties(true));

        assertThatThrownBy(() -> guard.check(URI.create("file:///etc/passwd")))
                .isInstanceOf(BlockedTargetException.class);
    }

    private static ProbeProperties properties(boolean allowPrivateTargets) {
        return new ProbeProperties(null, null, 1000, null, allowPrivateTargets, "test", null);
    }
}
