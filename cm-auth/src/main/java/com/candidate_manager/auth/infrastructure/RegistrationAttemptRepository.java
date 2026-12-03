package com.candidate_manager.auth.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;

@Repository
@RequiredArgsConstructor
public class RegistrationAttemptRepository {

    private final JdbcClient jdbcClient;

    public int recordAttempt(String limitKey, Instant windowStart) {
        return jdbcClient.sql("""
                        INSERT INTO registration_attempt (limit_key, window_start, attempts)
                        VALUES (:limitKey, :windowStart, 1)
                        ON CONFLICT (limit_key, window_start)
                            DO UPDATE SET attempts = registration_attempt.attempts + 1
                        RETURNING attempts
                        """)
                .param("limitKey", limitKey)
                .param("windowStart", Timestamp.from(windowStart))
                .query(Integer.class)
                .single();
    }

    public int deleteWindowsStartedBefore(Instant cutoff) {
        return jdbcClient.sql("DELETE FROM registration_attempt WHERE window_start < :cutoff")
                .param("cutoff", Timestamp.from(cutoff))
                .update();
    }
}
