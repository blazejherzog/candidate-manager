package com.candidate_manager.shared.config.messaging.operations.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

@Repository
@RequiredArgsConstructor
public class OperationsAlertThrottle {

    private final JdbcClient jdbcClient;

    public boolean claim(String alertKey, Instant now, Duration repeatInterval) {
        int claimedRows = jdbcClient.sql("""
                        INSERT INTO operations_alert (alert_key, last_raised_at)
                        VALUES (:alertKey, :now)
                        ON CONFLICT (alert_key)
                            DO UPDATE SET last_raised_at = EXCLUDED.last_raised_at
                            WHERE operations_alert.last_raised_at <= :repeatAllowedFrom
                        """)
                .param("alertKey", alertKey)
                .param("now", Timestamp.from(now))
                .param("repeatAllowedFrom", Timestamp.from(now.minus(repeatInterval)))
                .update();
        return claimedRows == 1;
    }
}
