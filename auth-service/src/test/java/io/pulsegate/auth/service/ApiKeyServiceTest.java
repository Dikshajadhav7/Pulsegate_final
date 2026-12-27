package io.pulsegate.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import io.pulsegate.auth.dto.ApiKeyDtos;
import io.pulsegate.auth.model.ApiKey;
import io.pulsegate.auth.model.WorkspaceRole;
import io.pulsegate.auth.repository.ApiKeyRepository;
import io.pulsegate.common.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

class ApiKeyServiceTest {

    private static final Instant NOW = Instant.parse("2025-01-15T10:00:00Z");

    private final ApiKeyRepository apiKeyRepository = mock(ApiKeyRepository.class);
    private final WorkspaceService workspaceService = mock(WorkspaceService.class);
    private ApiKeyService apiKeyService;

    @BeforeEach
    void setUp() {
        apiKeyService = new ApiKeyService(apiKeyRepository, workspaceService, new SecureRandom(), Clock.fixed(NOW, ZoneOffset.UTC));
        when(apiKeyRepository.save(any(ApiKey.class))).thenAnswer(invocation -> {
            ApiKey saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 11L);
            return saved;
        });
    }

    @Test
    void storesOnlyTheDigestOfTheGeneratedKey() {
        when(workspaceService.requireRole(1L, 5L)).thenReturn(WorkspaceRole.OWNER);

        ApiKeyDtos.Created created = apiKeyService.create(1L, 5L, " ci-runner ", 30);

        ArgumentCaptor<ApiKey> stored = ArgumentCaptor.forClass(ApiKey.class);
        verify(apiKeyRepository).save(stored.capture());
        assertThat(created.rawKey()).startsWith("pg_").hasSize(3 + 43);
        assertThat(created.rawKey().substring(3)).startsWith(created.keyPrefix());
        assertThat(created.keyPrefix()).hasSize(8);
        assertThat(stored.getValue().getKeyHash()).isEqualTo(ApiKeyService.sha256Hex(created.rawKey()));
        assertThat(stored.getValue().getKeyHash()).doesNotContain(created.rawKey());
        assertThat(stored.getValue().getName()).isEqualTo("ci-runner");
        assertThat(created.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(30)));
    }

    @Test
    void plainMembersCannotCreateKeys() {
        when(workspaceService.requireRole(1L, 5L)).thenReturn(WorkspaceRole.MEMBER);

        assertThatThrownBy(() -> apiKeyService.create(1L, 5L, "ci", null))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.status()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(apiKeyRepository, never()).save(any());
    }

    @Test
    void rejectsExpiredKeysDuringVerification() {
        ApiKey expired = new ApiKey(1L, "abcdefgh", "hash", "old", NOW.minus(Duration.ofDays(10)), NOW.minusSeconds(1));
        when(apiKeyRepository.findByKeyHash("hash")).thenReturn(Optional.of(expired));

        assertThat(apiKeyService.verify("hash")).isEmpty();
    }

    @Test
    void acceptsKeysWithoutExpiry() {
        ApiKey key = new ApiKey(4L, "abcdefgh", "hash", "forever", NOW, null);
        ReflectionTestUtils.setField(key, "id", 9L);
        when(apiKeyRepository.findByKeyHash("hash")).thenReturn(Optional.of(key));

        assertThat(apiKeyService.verify("hash")).contains(new ApiKeyDtos.Verified(9L, 4L));
    }

    @Test
    void digestMatchesTheSha256TestVectorSharedWithTheGateway() {
        assertThat(ApiKeyService.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
}
