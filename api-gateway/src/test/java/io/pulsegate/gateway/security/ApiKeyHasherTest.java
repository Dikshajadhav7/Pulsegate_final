package io.pulsegate.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ApiKeyHasherTest {

    @Test
    void digestMatchesTheSha256TestVectorSharedWithTheAuthService() {
        assertThat(ApiKeyHasher.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void verifiedKeyRoundTripsThroughItsCacheEncoding() {
        ApiKeyVerificationClient.VerifiedApiKey verified = new ApiKeyVerificationClient.VerifiedApiKey(12L, 34L);

        assertThat(ApiKeyVerificationClient.VerifiedApiKey.decode(verified.encode())).isEqualTo(verified);
    }
}
