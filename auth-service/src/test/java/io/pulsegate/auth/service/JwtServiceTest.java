package io.pulsegate.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.SignedJWT;
import io.pulsegate.auth.config.JwtProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final Instant NOW = Instant.parse("2025-01-15T10:00:00Z");

    private RSAKey signingKey;
    private JwtService jwtService;

    @BeforeEach
    void setUp() throws Exception {
        signingKey = new RSAKeyGenerator(2048).keyID("test-key").algorithm(JWSAlgorithm.RS256).generate();
        JwtProperties properties = new JwtProperties("pulsegate-auth", Duration.ofMinutes(30), null, null, "test-key");
        jwtService = new JwtService(signingKey, properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void issuesRs256TokenVerifiableWithThePublishedPublicKey() throws Exception {
        JwtService.IssuedToken token = jwtService.issueAccessToken(42L, "ops@example.com", List.of(3L, 7L));

        SignedJWT parsed = SignedJWT.parse(token.accessToken());
        RSAKey publishedKey = (RSAKey) JWKSet.parse(jwtService.publicJwkSet()).getKeyByKeyId("test-key");

        assertThat(parsed.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.RS256);
        assertThat(parsed.verify(new RSASSAVerifier(publishedKey))).isTrue();
        assertThat(token.expiresInSeconds()).isEqualTo(1800);
    }

    @Test
    void carriesIdentityAndWorkspaceClaimsConsumedByTheGateway() throws Exception {
        SignedJWT parsed = SignedJWT.parse(jwtService.issueAccessToken(42L, "ops@example.com", List.of(3L, 7L)).accessToken());

        assertThat(parsed.getJWTClaimsSet().getSubject()).isEqualTo("42");
        assertThat(parsed.getJWTClaimsSet().getIssuer()).isEqualTo("pulsegate-auth");
        assertThat(parsed.getJWTClaimsSet().getStringClaim("scope")).isEqualTo("user");
        assertThat(parsed.getJWTClaimsSet().getStringClaim("email")).isEqualTo("ops@example.com");
        assertThat(parsed.getJWTClaimsSet().getListClaim("wsp")).containsExactly(3L, 7L);
        assertThat(parsed.getJWTClaimsSet().getExpirationTime().toInstant()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void neverPublishesPrivateKeyMaterial() {
        Map<String, Object> jwks = jwtService.publicJwkSet();

        assertThat((List<Map<String, Object>>) jwks.get("keys"))
                .singleElement()
                .satisfies(key -> assertThat(key).containsKeys("n", "e", "kid").doesNotContainKeys("d", "p", "q", "dp", "dq", "qi"));
    }
}
