package com.candidate_manager.meeting.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class MeetingSchedulingRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public List<UUID> claimChosenSlots(int batchSize, Instant now, Instant claimedUntil) {
        return jdbcTemplate.queryForList("""
                UPDATE meeting_proposal SET scheduling_claimed_until = :claimedUntil
                WHERE id IN (
                    SELECT id FROM meeting_proposal
                    WHERE status = 'SCHEDULING'
                      AND (scheduling_claimed_until IS NULL OR scheduling_claimed_until < :now)
                    ORDER BY updated_at, id
                    LIMIT :batchSize
                    FOR UPDATE SKIP LOCKED)
                RETURNING id
                """, new MapSqlParameterSource()
                .addValue("claimedUntil", Timestamp.from(claimedUntil))
                .addValue("now", Timestamp.from(now))
                .addValue("batchSize", batchSize), UUID.class);
    }
}
