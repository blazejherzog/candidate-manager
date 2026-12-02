package com.candidate_manager.notification.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class EmailPreferenceRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public boolean isEnabled(UUID userId) {
        return jdbcTemplate.query("SELECT enabled FROM email_preference WHERE user_id = :userId",
                new MapSqlParameterSource("userId", userId), (row, rowNumber) -> row.getBoolean("enabled"))
                .stream().findFirst().orElse(true);
    }

    public void save(UUID userId, boolean enabled, Instant now) {
        jdbcTemplate.update("""
                INSERT INTO email_preference (user_id, enabled, updated_at) VALUES (:userId, :enabled, :now)
                ON CONFLICT (user_id) DO UPDATE SET enabled = EXCLUDED.enabled, updated_at = EXCLUDED.updated_at
                """, new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("enabled", enabled)
                .addValue("now", Timestamp.from(now)));
    }
}
