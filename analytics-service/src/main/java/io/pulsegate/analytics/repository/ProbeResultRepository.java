package io.pulsegate.analytics.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import io.pulsegate.analytics.kafka.ProbeResultMessage;
import io.pulsegate.analytics.model.ProbeResult;
import io.pulsegate.analytics.model.TrendStats;
import io.pulsegate.analytics.service.BurnRateCalculator;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Plain JDBC rather than JPA: this table takes a write per probe, the insert
 * relies on ON CONFLICT for idempotency, and the reads are aggregates that
 * would be native queries under JPA anyway.
 */
@Repository
public class ProbeResultRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ProbeResultRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return false when this exact result was already stored (a redelivery) */
    public boolean insert(ProbeResultMessage message) {
        int inserted = jdbc.update("""
                INSERT INTO probe_results (endpoint_id, workspace_id, timestamp, status, http_code, latency_ms, response_size)
                VALUES (:endpointId, :workspaceId, :timestamp, :status, :httpCode, :latencyMs, :responseSize)
                ON CONFLICT (endpoint_id, timestamp) DO NOTHING
                """, new MapSqlParameterSource()
                .addValue("endpointId", message.endpointId())
                .addValue("workspaceId", message.workspaceId())
                .addValue("timestamp", toOffset(message.timestamp()))
                .addValue("status", message.status())
                .addValue("httpCode", message.httpCode())
                .addValue("latencyMs", message.latencyMs() == null ? null : Math.toIntExact(message.latencyMs()))
                .addValue("responseSize", message.responseSize()));
        return inserted == 1;
    }

    public Optional<Long> findWorkspaceId(long endpointId) {
        List<Long> workspaceIds = jdbc.queryForList(
                "SELECT workspace_id FROM probe_results WHERE endpoint_id = :endpointId ORDER BY timestamp DESC LIMIT 1",
                new MapSqlParameterSource("endpointId", endpointId), Long.class);
        return workspaceIds.stream().findFirst();
    }

    public List<ProbeResult> findBetween(long endpointId, Instant from, Instant to, int limit) {
        return jdbc.query("""
                SELECT endpoint_id, timestamp, status, http_code, latency_ms, response_size
                FROM probe_results
                WHERE endpoint_id = :endpointId AND timestamp >= :from AND timestamp < :to
                ORDER BY timestamp DESC
                LIMIT :limit
                """, new MapSqlParameterSource()
                .addValue("endpointId", endpointId)
                .addValue("from", toOffset(from))
                .addValue("to", toOffset(to))
                .addValue("limit", limit), (resultSet, rowNumber) -> new ProbeResult(
                resultSet.getLong("endpoint_id"),
                instant(resultSet, "timestamp"),
                resultSet.getString("status"),
                nullableInt(resultSet, "http_code"),
                nullableInt(resultSet, "latency_ms"),
                nullableInt(resultSet, "response_size")));
    }

    public TrendStats trends(long endpointId, Instant since) {
        return jdbc.queryForObject("""
                SELECT count(*)                                                    AS total,
                       count(*) FILTER (WHERE status <> 'DOWN')                    AS healthy,
                       avg(latency_ms)                                             AS avg_latency,
                       percentile_cont(0.50) WITHIN GROUP (ORDER BY latency_ms)    AS p50,
                       percentile_cont(0.95) WITHIN GROUP (ORDER BY latency_ms)    AS p95,
                       percentile_cont(0.99) WITHIN GROUP (ORDER BY latency_ms)    AS p99
                FROM probe_results
                WHERE endpoint_id = :endpointId AND timestamp >= :since
                """, new MapSqlParameterSource()
                .addValue("endpointId", endpointId)
                .addValue("since", toOffset(since)), (resultSet, rowNumber) -> new TrendStats(
                resultSet.getLong("total"),
                resultSet.getLong("healthy"),
                nullableDouble(resultSet, "avg_latency"),
                nullableDouble(resultSet, "p50"),
                nullableDouble(resultSet, "p95"),
                nullableDouble(resultSet, "p99")));
    }

    public List<SeriesBucket> series(long endpointId, Instant since, Duration bucket) {
        return jdbc.query("""
                SELECT date_bin(CAST(:bucket AS interval), timestamp, TIMESTAMPTZ '2000-01-01') AS bucket_start,
                       count(*)                                                  AS checks,
                       count(*) FILTER (WHERE status = 'DOWN')                   AS failures,
                       avg(latency_ms)                                           AS avg_latency,
                       percentile_cont(0.95) WITHIN GROUP (ORDER BY latency_ms)  AS p95
                FROM probe_results
                WHERE endpoint_id = :endpointId AND timestamp >= :since
                GROUP BY bucket_start
                ORDER BY bucket_start
                """, new MapSqlParameterSource()
                .addValue("endpointId", endpointId)
                .addValue("since", toOffset(since))
                .addValue("bucket", bucket.toSeconds() + " seconds"), (resultSet, rowNumber) -> new SeriesBucket(
                instant(resultSet, "bucket_start"),
                resultSet.getLong("checks"),
                resultSet.getLong("failures"),
                nullableDouble(resultSet, "avg_latency"),
                nullableDouble(resultSet, "p95")));
    }

    public List<EndpointWindow> workspaceSummary(long workspaceId, Instant since) {
        return jdbc.query("""
                WITH latest AS (
                    SELECT DISTINCT ON (endpoint_id) endpoint_id, status, latency_ms, timestamp
                    FROM probe_results
                    WHERE workspace_id = :workspaceId AND timestamp >= :since
                    ORDER BY endpoint_id, timestamp DESC
                ), window_stats AS (
                    SELECT endpoint_id,
                           count(*)                                 AS total,
                           count(*) FILTER (WHERE status <> 'DOWN') AS healthy,
                           avg(latency_ms)                          AS avg_latency
                    FROM probe_results
                    WHERE workspace_id = :workspaceId AND timestamp >= :since
                    GROUP BY endpoint_id
                )
                SELECT latest.endpoint_id, latest.status, latest.latency_ms, latest.timestamp,
                       window_stats.total, window_stats.healthy, window_stats.avg_latency
                FROM latest JOIN window_stats USING (endpoint_id)
                ORDER BY latest.endpoint_id
                """, new MapSqlParameterSource()
                .addValue("workspaceId", workspaceId)
                .addValue("since", toOffset(since)), (resultSet, rowNumber) -> new EndpointWindow(
                resultSet.getLong("endpoint_id"),
                resultSet.getString("status"),
                nullableInt(resultSet, "latency_ms"),
                instant(resultSet, "timestamp"),
                resultSet.getLong("total"),
                resultSet.getLong("healthy"),
                nullableDouble(resultSet, "avg_latency")));
    }

    public List<SparklinePoint> workspaceSparklines(long workspaceId, Instant since, Duration bucket) {
        return jdbc.query("""
                SELECT endpoint_id,
                       date_bin(CAST(:bucket AS interval), timestamp, TIMESTAMPTZ '2000-01-01') AS bucket_start,
                       avg(latency_ms) AS avg_latency
                FROM probe_results
                WHERE workspace_id = :workspaceId AND timestamp >= :since
                GROUP BY endpoint_id, bucket_start
                ORDER BY endpoint_id, bucket_start
                """, new MapSqlParameterSource()
                .addValue("workspaceId", workspaceId)
                .addValue("since", toOffset(since))
                .addValue("bucket", bucket.toSeconds() + " seconds"), (resultSet, rowNumber) -> new SparklinePoint(
                resultSet.getLong("endpoint_id"),
                instant(resultSet, "bucket_start"),
                nullableDouble(resultSet, "avg_latency")));
    }

    /**
     * Counts for all three SLA windows in one index range scan over the
     * period. Scoped by workspace as well as endpoint: a policy may be created
     * before its endpoint has reported, and must never count results that
     * later arrive under another workspace.
     */
    public BurnRateCalculator.WindowCounts windowCounts(
            long workspaceId, long endpointId, Instant shortSince, Instant longSince, Instant periodSince) {
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE timestamp >= :shortSince)                      AS short_total,
                       count(*) FILTER (WHERE timestamp >= :shortSince AND status = 'DOWN')  AS short_failures,
                       count(*) FILTER (WHERE timestamp >= :longSince)                       AS long_total,
                       count(*) FILTER (WHERE timestamp >= :longSince AND status = 'DOWN')   AS long_failures,
                       count(*)                                                              AS period_total,
                       count(*) FILTER (WHERE status = 'DOWN')                               AS period_failures
                FROM probe_results
                WHERE endpoint_id = :endpointId AND timestamp >= :periodSince AND workspace_id = :workspaceId
                """, new MapSqlParameterSource()
                .addValue("workspaceId", workspaceId)
                .addValue("endpointId", endpointId)
                .addValue("shortSince", toOffset(shortSince))
                .addValue("longSince", toOffset(longSince))
                .addValue("periodSince", toOffset(periodSince)), (resultSet, rowNumber) -> new BurnRateCalculator.WindowCounts(
                resultSet.getLong("short_total"),
                resultSet.getLong("short_failures"),
                resultSet.getLong("long_total"),
                resultSet.getLong("long_failures"),
                resultSet.getLong("period_total"),
                resultSet.getLong("period_failures")));
    }

    public int deleteOlderThan(Instant cutoff) {
        return jdbc.update("DELETE FROM probe_results WHERE timestamp < :cutoff",
                new MapSqlParameterSource("cutoff", toOffset(cutoff)));
    }

    public record SeriesBucket(Instant bucketStart, long checks, long failures, Double avgLatency, Double p95) {
    }

    public record EndpointWindow(
            long endpointId,
            String lastStatus,
            Integer lastLatencyMs,
            Instant lastCheckedAt,
            long totalChecks,
            long healthyChecks,
            Double avgLatency) {
    }

    public record SparklinePoint(long endpointId, Instant bucketStart, Double avgLatency) {
    }

    static OffsetDateTime toOffset(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    static Instant instant(ResultSet resultSet, String column) throws SQLException {
        OffsetDateTime value = resultSet.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    static Integer nullableInt(ResultSet resultSet, String column) throws SQLException {
        int value = resultSet.getInt(column);
        return resultSet.wasNull() ? null : value;
    }

    static Double nullableDouble(ResultSet resultSet, String column) throws SQLException {
        double value = resultSet.getDouble(column);
        return resultSet.wasNull() ? null : value;
    }
}
