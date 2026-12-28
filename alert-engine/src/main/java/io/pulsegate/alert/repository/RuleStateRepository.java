package io.pulsegate.alert.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.OptionalInt;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RuleStateRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public RuleStateRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Applies one evaluation atomically: the count grows on a breach and
     * resets otherwise. The WHERE clause on the conflict path rejects any
     * event not newer than the last one applied, which makes redelivery a
     * no-op even when two consumers race on the same rule.
     *
     * @return the new consecutive-breach count, or empty if the event was stale
     */
    public OptionalInt record(long ruleId, boolean breached, Instant observedAt) {
        List<Integer> counts = jdbc.queryForList("""
                INSERT INTO rule_states (rule_id, consecutive_breaches, last_event_at)
                VALUES (:ruleId, CASE WHEN :breached THEN 1 ELSE 0 END, :observedAt)
                ON CONFLICT (rule_id) DO UPDATE
                SET consecutive_breaches = CASE WHEN :breached THEN rule_states.consecutive_breaches + 1 ELSE 0 END,
                    last_event_at = EXCLUDED.last_event_at
                WHERE rule_states.last_event_at < EXCLUDED.last_event_at
                RETURNING consecutive_breaches
                """, new MapSqlParameterSource()
                .addValue("ruleId", ruleId)
                .addValue("breached", breached)
                .addValue("observedAt", OffsetDateTime.ofInstant(observedAt, ZoneOffset.UTC)), Integer.class);
        return counts.isEmpty() ? OptionalInt.empty() : OptionalInt.of(counts.get(0));
    }

    /** A changed rule starts counting afresh, so breaches seen under its old condition do not carry over. */
    public void reset(long ruleId) {
        jdbc.update("DELETE FROM rule_states WHERE rule_id = :ruleId", new MapSqlParameterSource("ruleId", ruleId));
    }
}
