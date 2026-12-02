package com.candidate_manager.notification.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class EmailDeliveryRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public void enqueue(UUID notificationId, UUID recipientUserId, Instant now) {
        jdbcTemplate.update("""
                INSERT INTO email_delivery (id, notification_id, recipient_user_id, status, created_at)
                VALUES (:id, :notificationId, :recipientUserId, 'PENDING', :now)
                """, new MapSqlParameterSource()
                .addValue("id", UUID.randomUUID())
                .addValue("notificationId", notificationId)
                .addValue("recipientUserId", recipientUserId)
                .addValue("now", Timestamp.from(now)));
    }

    public List<ClaimedDelivery> claimReadyRecipients(int recipientLimit, int maxAttempts, Instant readyBefore, Instant now,
                                                      Instant claimedUntil) {
        return jdbcTemplate.query("""
                        UPDATE email_delivery SET claimed_until = :claimedUntil
                        WHERE id IN (
                            SELECT delivery.id FROM email_delivery delivery
                            WHERE delivery.status = 'PENDING'
                              AND delivery.attempts < :maxAttempts
                              AND (delivery.claimed_until IS NULL OR delivery.claimed_until < :now)
                              AND delivery.recipient_user_id IN (
                                  SELECT ready.recipient_user_id FROM email_delivery ready
                                  WHERE ready.status = 'PENDING'
                                    AND ready.attempts < :maxAttempts
                                    AND (ready.claimed_until IS NULL OR ready.claimed_until < :now)
                                  GROUP BY ready.recipient_user_id
                                  HAVING MIN(ready.created_at) <= :readyBefore
                                  ORDER BY MIN(ready.created_at)
                                  LIMIT :recipientLimit)
                            FOR UPDATE SKIP LOCKED)
                        RETURNING id, notification_id, recipient_user_id
                        """, new MapSqlParameterSource()
                        .addValue("claimedUntil", Timestamp.from(claimedUntil))
                        .addValue("maxAttempts", maxAttempts)
                        .addValue("now", Timestamp.from(now))
                        .addValue("readyBefore", Timestamp.from(readyBefore))
                        .addValue("recipientLimit", recipientLimit),
                (row, rowNumber) -> new ClaimedDelivery(row.getObject("id", UUID.class),
                        row.getObject("notification_id", UUID.class), row.getObject("recipient_user_id", UUID.class)));
    }

    public void finish(Collection<UUID> deliveryIds, DeliveryOutcome outcome, Instant now) {
        if (deliveryIds.isEmpty()) {
            return;
        }
        jdbcTemplate.update("""
                UPDATE email_delivery SET status = :status, finished_at = :now, claimed_until = NULL
                WHERE id IN (:ids) AND status = 'PENDING'
                """, new MapSqlParameterSource()
                .addValue("status", outcome.name())
                .addValue("now", Timestamp.from(now))
                .addValue("ids", deliveryIds));
    }

    public void recordFailedAttempt(Collection<UUID> deliveryIds, int maxAttempts, Instant now) {
        if (deliveryIds.isEmpty()) {
            return;
        }
        jdbcTemplate.update("""
                UPDATE email_delivery
                SET attempts = attempts + 1,
                    claimed_until = NULL,
                    status = CASE WHEN attempts + 1 >= :maxAttempts THEN 'FAILED' ELSE 'PENDING' END,
                    finished_at = CASE WHEN attempts + 1 >= :maxAttempts THEN CAST(:now AS TIMESTAMPTZ) END
                WHERE id IN (:ids) AND status = 'PENDING'
                """, new MapSqlParameterSource()
                .addValue("maxAttempts", maxAttempts)
                .addValue("now", Timestamp.from(now))
                .addValue("ids", deliveryIds));
    }

    public int deleteFinishedBefore(Instant finishedBefore) {
        return jdbcTemplate.update("DELETE FROM email_delivery WHERE status <> 'PENDING' AND finished_at < :finishedBefore",
                new MapSqlParameterSource("finishedBefore", Timestamp.from(finishedBefore)));
    }

    public record ClaimedDelivery(UUID id, UUID notificationId, UUID recipientUserId) {
    }

    public enum DeliveryOutcome {
        SENT,
        SKIPPED
    }
}
