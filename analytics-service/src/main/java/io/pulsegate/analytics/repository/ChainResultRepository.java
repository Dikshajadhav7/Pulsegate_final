package io.pulsegate.analytics.repository;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.pulsegate.analytics.kafka.ChainResultMessage;
import io.pulsegate.analytics.model.ChainResult;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ChainResultRepository {

    private static final TypeReference<List<ChainResultMessage.Step>> STEPS = new TypeReference<>() {
    };

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public ChainResultRepository(NamedParameterJdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public boolean insert(ChainResultMessage message) throws JsonProcessingException {
        int inserted = jdbc.update("""
                INSERT INTO chain_results (chain_id, endpoint_id, workspace_id, timestamp, overall_status, steps)
                VALUES (:chainId, :endpointId, :workspaceId, :timestamp, :overallStatus, CAST(:steps AS jsonb))
                ON CONFLICT (endpoint_id, timestamp) DO NOTHING
                """, new MapSqlParameterSource()
                .addValue("chainId", message.chainId())
                .addValue("endpointId", message.endpointId())
                .addValue("workspaceId", message.workspaceId())
                .addValue("timestamp", ProbeResultRepository.toOffset(message.timestamp()))
                .addValue("overallStatus", message.overallStatus())
                .addValue("steps", objectMapper.writeValueAsString(message.steps() == null ? List.of() : message.steps())));
        return inserted == 1;
    }

    public List<ChainResult> findLatest(long endpointId, int limit) {
        return jdbc.query("""
                SELECT chain_id, endpoint_id, timestamp, overall_status, steps::text AS steps
                FROM chain_results
                WHERE endpoint_id = :endpointId
                ORDER BY timestamp DESC
                LIMIT :limit
                """, new MapSqlParameterSource()
                .addValue("endpointId", endpointId)
                .addValue("limit", limit), (resultSet, rowNumber) -> {
            try {
                return new ChainResult(
                        resultSet.getLong("chain_id"),
                        resultSet.getLong("endpoint_id"),
                        ProbeResultRepository.instant(resultSet, "timestamp"),
                        resultSet.getString("overall_status"),
                        objectMapper.readValue(resultSet.getString("steps"), STEPS));
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("Stored chain steps are not valid JSON", exception);
            }
        });
    }

    public int deleteOlderThan(Instant cutoff) {
        return jdbc.update("DELETE FROM chain_results WHERE timestamp < :cutoff",
                new MapSqlParameterSource("cutoff", ProbeResultRepository.toOffset(cutoff)));
    }
}
