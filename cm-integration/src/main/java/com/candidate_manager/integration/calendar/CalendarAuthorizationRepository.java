package com.candidate_manager.integration.calendar;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class CalendarAuthorizationRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    void save(String state, UUID recruiterUserId, String codeVerifier, Instant expiresAt) {
        jdbcTemplate.update("""
                INSERT INTO calendar_authorization (state, recruiter_user_id, code_verifier, expires_at)
                VALUES (:state, :recruiterUserId, :codeVerifier, :expiresAt)
                """, new MapSqlParameterSource()
                .addValue("state", state)
                .addValue("recruiterUserId", recruiterUserId)
                .addValue("codeVerifier", codeVerifier)
                .addValue("expiresAt", Timestamp.from(expiresAt)));
    }

    Optional<String> consume(String state, UUID recruiterUserId, Instant now) {
        return jdbcTemplate.query("""
                        DELETE FROM calendar_authorization
                        WHERE state = :state AND recruiter_user_id = :recruiterUserId
                        RETURNING code_verifier, expires_at
                        """, new MapSqlParameterSource()
                        .addValue("state", state)
                        .addValue("recruiterUserId", recruiterUserId),
                (row, rowNumber) -> row.getTimestamp("expires_at").toInstant().isAfter(now)
                        ? row.getString("code_verifier")
                        : null).stream().filter(verifier -> verifier != null).findFirst();
    }

    void deleteExpired(Instant now) {
        jdbcTemplate.update("DELETE FROM calendar_authorization WHERE expires_at < :now",
                new MapSqlParameterSource("now", Timestamp.from(now)));
    }
}
