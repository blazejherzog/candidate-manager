package com.candidate_manager.shared.config.messaging.operations.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PendingOutboxRepository {

    private final JdbcClient jdbcClient;

    public Optional<Instant> oldestPendingCreatedAt() {
        return jdbcClient.sql("""
                        SELECT min(created_at)
                        FROM outbox_event
                        WHERE published_at IS NULL
                        """)
                .query(Timestamp.class)
                .list()
                .stream()
                .filter(Objects::nonNull)
                .map(Timestamp::toInstant)
                .findFirst();
    }
}
