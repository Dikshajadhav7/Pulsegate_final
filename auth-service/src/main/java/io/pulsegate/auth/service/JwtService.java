package io.pulsegate.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.pulsegate.auth.config.JwtProperties;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    static final String WORKSPACES_CLAIM = "wsp";
    static final String EMAIL_CLAIM = "email";
    static final String SCOPE_CLAIM = "scope";
    static final String USER_SCOPE = "user";

    private final RSAKey signingKey;
    private final JwtProperties properties;
    private final Clock clock;

    public JwtService(RSAKey jwtSigningKey, JwtProperties properties, Clock clock) {
        this.signingKey = jwtSigningKey;
        this.properties = properties;
        this.clock = clock;
    }

    public IssuedToken issueAccessToken(long userId, String email, Collection<Long> workspaceIds) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(properties.accessTokenTtl());
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(properties.issuer())
                .subject(Long.toString(userId))
                .jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(issuedAt))
                .notBeforeTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .claim(EMAIL_CLAIM, email)
                .claim(SCOPE_CLAIM, USER_SCOPE)
                .claim(WORKSPACES_CLAIM, List.copyOf(workspaceIds))
                .build();
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .keyID(signingKey.getKeyID())
                .type(JOSEObjectType.JWT)
                .build();
        SignedJWT jwt = new SignedJWT(header, claims);
        try {
            jwt.sign(new RSASSASigner(signingKey));
        } catch (JOSEException exception) {
            throw new IllegalStateException("Failed to sign access token", exception);
        }
        return new IssuedToken(jwt.serialize(), properties.accessTokenTtl().toSeconds());
    }

    public Map<String, Object> publicJwkSet() {
        return new JWKSet(signingKey.toPublicJWK()).toJSONObject();
    }

    public record IssuedToken(String accessToken, long expiresInSeconds) {
    }
}
