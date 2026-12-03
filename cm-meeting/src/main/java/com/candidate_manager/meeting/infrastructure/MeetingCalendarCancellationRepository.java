package com.candidate_manager.meeting.infrastructure;

import com.candidate_manager.meeting.domain.ScheduledCalendarEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class MeetingCalendarCancellationRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public void enqueue(UUID proposalId, UUID recruiterUserId, ScheduledCalendarEvent event, String comment, Instant now) {
        jdbcTemplate.update("""
                INSERT INTO meeting_calendar_cancellation (id, proposal_id, recruiter_user_id, calendar_event_id, meeting_key,
                                                           comment, status, attempts, created_at)
                VALUES (gen_random_uuid(), :proposalId, :recruiterUserId, :calendarEventId, :meetingKey, :comment, 'PENDING', 0, :now)
                ON CONFLICT (calendar_event_id) DO NOTHING
                """, new MapSqlParameterSource()
                .addValue("proposalId", proposalId)
                .addValue("recruiterUserId", recruiterUserId)
                .addValue("calendarEventId", event.calendarEventId())
                .addValue("meetingKey", event.meetingKey())
                .addValue("comment", comment)
                .addValue("now", Timestamp.from(now)));
    }

    public List<CalendarEventCancellation> claimPending(int batchSize, Instant now, Instant claimedUntil) {
        return jdbcTemplate.query("""
                UPDATE meeting_calendar_cancellation SET claimed_until = :claimedUntil
                WHERE id IN (
                    SELECT id FROM meeting_calendar_cancellation
                    WHERE status = 'PENDING'
                      AND (claimed_until IS NULL OR claimed_until < :now)
                    ORDER BY created_at, id
                    LIMIT :batchSize
                    FOR UPDATE SKIP LOCKED)
                RETURNING id, recruiter_user_id, calendar_event_id, comment
                """, new MapSqlParameterSource()
                .addValue("claimedUntil", Timestamp.from(claimedUntil))
                .addValue("now", Timestamp.from(now))
                .addValue("batchSize", batchSize), (row, rowNumber) -> new CalendarEventCancellation(
                row.getObject("id", UUID.class),
                row.getObject("recruiter_user_id", UUID.class),
                row.getString("calendar_event_id"),
                row.getString("comment")));
    }

    public Set<UUID> pendingMeetingKeysOf(UUID recruiterUserId) {
        return Set.copyOf(jdbcTemplate.queryForList("""
                SELECT meeting_key FROM meeting_calendar_cancellation
                WHERE recruiter_user_id = :recruiterUserId AND status = 'PENDING'
                """, new MapSqlParameterSource("recruiterUserId", recruiterUserId), UUID.class));
    }

    public boolean finish(UUID id, CancellationResult result, Instant now) {
        return jdbcTemplate.update("""
                UPDATE meeting_calendar_cancellation SET status = :status, finished_at = :now, claimed_until = NULL
                WHERE id = :id AND status = 'PENDING'
                """, new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("status", result.name())
                .addValue("now", Timestamp.from(now))) == 1;
    }

    public boolean recordFailedAttemptAndCheckAbandoned(UUID id, int maxAttempts, Instant now) {
        List<String> statuses = jdbcTemplate.queryForList("""
                UPDATE meeting_calendar_cancellation
                SET attempts = attempts + 1,
                    claimed_until = NULL,
                    status = CASE WHEN attempts + 1 >= :maxAttempts THEN 'ABANDONED' ELSE 'PENDING' END,
                    finished_at = CASE WHEN attempts + 1 >= :maxAttempts THEN CAST(:now AS TIMESTAMPTZ) END
                WHERE id = :id AND status = 'PENDING'
                RETURNING status
                """, new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("maxAttempts", maxAttempts)
                .addValue("now", Timestamp.from(now)), String.class);
        return statuses.contains(CancellationResult.ABANDONED.name());
    }

    public enum CancellationResult {
        DONE,
        ABANDONED
    }

    public record CalendarEventCancellation(UUID id, UUID recruiterUserId, String calendarEventId, String comment) {
    }
}
