package com.candidate_manager.integration.calendar;

import com.candidate_manager.shared.integration.CalendarStatus;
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
class CalendarConnectionRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    Optional<StoredConnection> find(UUID recruiterUserId) {
        return jdbcTemplate.query("""
                        SELECT status, account_email, encrypted_refresh_token FROM calendar_connection
                        WHERE recruiter_user_id = :recruiterUserId
                        """, new MapSqlParameterSource("recruiterUserId", recruiterUserId),
                (row, rowNumber) -> new StoredConnection(CalendarStatus.valueOf(row.getString("status")),
                        row.getString("account_email"), row.getString("encrypted_refresh_token"))).stream().findFirst();
    }

    void saveConnected(UUID recruiterUserId, String accountEmail, String encryptedRefreshToken, Instant now) {
        jdbcTemplate.update("""
                INSERT INTO calendar_connection (recruiter_user_id, provider, account_email, encrypted_refresh_token,
                                                 status, connected_at, updated_at)
                VALUES (:recruiterUserId, 'MICROSOFT', :accountEmail, :token, 'CONNECTED', :now, :now)
                ON CONFLICT (recruiter_user_id) DO UPDATE
                    SET account_email = EXCLUDED.account_email, encrypted_refresh_token = EXCLUDED.encrypted_refresh_token,
                        status = 'CONNECTED', connected_at = EXCLUDED.connected_at, updated_at = EXCLUDED.updated_at
                """, new MapSqlParameterSource()
                .addValue("recruiterUserId", recruiterUserId)
                .addValue("accountEmail", accountEmail)
                .addValue("token", encryptedRefreshToken)
                .addValue("now", Timestamp.from(now)));
    }

    void replaceRefreshToken(UUID recruiterUserId, String previousEncryptedToken, String encryptedRefreshToken, Instant now) {
        jdbcTemplate.update("""
                UPDATE calendar_connection SET encrypted_refresh_token = :token, updated_at = :now
                WHERE recruiter_user_id = :recruiterUserId AND encrypted_refresh_token = :previousToken
                """, new MapSqlParameterSource()
                .addValue("recruiterUserId", recruiterUserId)
                .addValue("previousToken", previousEncryptedToken)
                .addValue("token", encryptedRefreshToken)
                .addValue("now", Timestamp.from(now)));
    }

    void markReconnectRequired(UUID recruiterUserId, String rejectedEncryptedToken, Instant now) {
        jdbcTemplate.update("""
                UPDATE calendar_connection SET status = 'RECONNECT_REQUIRED', updated_at = :now
                WHERE recruiter_user_id = :recruiterUserId AND encrypted_refresh_token = :rejectedToken
                """, new MapSqlParameterSource()
                .addValue("recruiterUserId", recruiterUserId)
                .addValue("rejectedToken", rejectedEncryptedToken)
                .addValue("now", Timestamp.from(now)));
    }

    void delete(UUID recruiterUserId) {
        jdbcTemplate.update("DELETE FROM calendar_connection WHERE recruiter_user_id = :recruiterUserId",
                new MapSqlParameterSource("recruiterUserId", recruiterUserId));
    }

    record StoredConnection(CalendarStatus status, String accountEmail, String encryptedRefreshToken) {

        @Override
        public String toString() {
            return "StoredConnection[status=%s]".formatted(status);
        }
    }
}
