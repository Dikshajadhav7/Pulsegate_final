package io.pulsegate.auth.repository;

import java.util.List;
import java.util.Optional;

import io.pulsegate.auth.model.ApiKey;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApiKeyRepository extends JpaRepository<ApiKey, Long> {

    Optional<ApiKey> findByKeyHash(String keyHash);

    Optional<ApiKey> findByIdAndWorkspaceId(long id, long workspaceId);

    List<ApiKey> findByWorkspaceIdOrderByCreatedAtDesc(long workspaceId);
}
