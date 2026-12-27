package io.pulsegate.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import io.pulsegate.auth.dto.ApiKeyDtos;
import io.pulsegate.auth.model.ApiKey;
import io.pulsegate.auth.repository.ApiKeyRepository;
import io.pulsegate.common.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keys are 256 bits of randomness, so a single unsalted SHA-256 is enough to
 * make a leaked table useless; a deliberately slow hash like Argon2 would only
 * add latency to every gateway cache miss without adding security.
 */
@Service
public class ApiKeyService {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyService.class);
    static final String KEY_PREFIX = "pg_";
    private static final int SECRET_BYTES = 32;
    private static final int DISPLAY_PREFIX_LENGTH = 8;

    private final ApiKeyRepository apiKeyRepository;
    private final WorkspaceService workspaceService;
    private final SecureRandom secureRandom;
    private final Clock clock;

    public ApiKeyService(
            ApiKeyRepository apiKeyRepository,
            WorkspaceService workspaceService,
            SecureRandom secureRandom,
            Clock clock) {
        this.apiKeyRepository = apiKeyRepository;
        this.workspaceService = workspaceService;
        this.secureRandom = secureRandom;
        this.clock = clock;
    }

    @Transactional
    public ApiKeyDtos.Created create(long workspaceId, long userId, String name, Integer expiresInDays) {
        requireKeyManager(workspaceId, userId);

        byte[] secret = new byte[SECRET_BYTES];
        secureRandom.nextBytes(secret);
        String encodedSecret = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        String rawKey = KEY_PREFIX + encodedSecret;
        String displayPrefix = encodedSecret.substring(0, DISPLAY_PREFIX_LENGTH);

        Instant now = clock.instant();
        Instant expiresAt = expiresInDays == null ? null : now.plus(Duration.ofDays(expiresInDays));
        ApiKey apiKey = apiKeyRepository.save(
                new ApiKey(workspaceId, displayPrefix, sha256Hex(rawKey), name.trim(), now, expiresAt));

        log.info("Created API key {} for workspace {}", apiKey.getId(), workspaceId);
        return new ApiKeyDtos.Created(apiKey.getId(), displayPrefix, rawKey, expiresAt);
    }

    @Transactional(readOnly = true)
    public List<ApiKeyDtos.Summary> list(long workspaceId, long userId) {
        workspaceService.requireRole(workspaceId, userId);
        return apiKeyRepository.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
                .map(key -> new ApiKeyDtos.Summary(
                        key.getId(), key.getName(), key.getKeyPrefix(), key.getCreatedAt(), key.getExpiresAt()))
                .toList();
    }

    @Transactional
    public void delete(long workspaceId, long keyId, long userId) {
        requireKeyManager(workspaceId, userId);
        ApiKey apiKey = apiKeyRepository.findByIdAndWorkspaceId(keyId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("API key", keyId));
        apiKeyRepository.delete(apiKey);
        log.info("Deleted API key {} from workspace {}", keyId, workspaceId);
    }

    @Transactional(readOnly = true)
    public Optional<ApiKeyDtos.Verified> verify(String keyHash) {
        Instant now = clock.instant();
        return apiKeyRepository.findByKeyHash(keyHash)
                .filter(key -> !key.isExpiredAt(now))
                .map(key -> new ApiKeyDtos.Verified(key.getId(), key.getWorkspaceId()));
    }

    private void requireKeyManager(long workspaceId, long userId) {
        if (!workspaceService.requireRole(workspaceId, userId).canManageKeys()) {
            throw ApiException.forbidden("Only workspace owners and admins can manage API keys");
        }
    }

    /** Must match the gateway's ApiKeyHasher exactly. */
    static String sha256Hex(String rawKey) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(rawKey.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the JVM specification", exception);
        }
    }
}
