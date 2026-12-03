package com.candidate_manager.meeting.application;

import com.candidate_manager.meeting.infrastructure.MeetingCalendarCancellationRepository;
import com.candidate_manager.meeting.infrastructure.MeetingCalendarCancellationRepository.CalendarEventCancellation;
import com.candidate_manager.meeting.infrastructure.MeetingCalendarCancellationRepository.CancellationResult;
import com.candidate_manager.shared.integration.CalendarReconnectRequiredException;
import com.candidate_manager.shared.integration.CalendarStatus;
import com.candidate_manager.shared.integration.RecruiterCalendar;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class MeetingCalendarCancellationService {

    private final MeetingCalendarCancellationRepository cancellationRepository;
    private final RecruiterCalendar recruiterCalendar;
    private final MeetingProperties properties;
    private final TransactionTemplate transactionTemplate;

    public int cancelCalendarEvents() {
        Instant now = Instant.now();
        List<CalendarEventCancellation> cancellations = transactionTemplate.execute(transaction -> cancellationRepository.claimPending(
                properties.scheduling().batchSize(), now, now.plus(properties.scheduling().claimDuration())));
        cancellations.forEach(this::cancel);
        return cancellations.size();
    }

    private void cancel(CalendarEventCancellation cancellation) {
        try {
            if (recruiterCalendar.statusOf(cancellation.recruiterUserId()) != CalendarStatus.CONNECTED) {
                abandon(cancellation, "the calendar is not connected");
                return;
            }
            recruiterCalendar.cancelMeeting(cancellation.recruiterUserId(), cancellation.calendarEventId(), cancellation.comment());
            transactionTemplate.executeWithoutResult(transaction ->
                    cancellationRepository.finish(cancellation.id(), CancellationResult.DONE, Instant.now()));
            log.info("Cancelled calendar event of cancellation {}", cancellation.id());
        } catch (CalendarReconnectRequiredException reconnectRequired) {
            abandon(cancellation, reconnectRequired.getMessage());
        } catch (RuntimeException failure) {
            log.warn("Cancelling calendar event of cancellation {} failed: {}", cancellation.id(), failure.getMessage());
            Boolean abandoned = transactionTemplate.execute(transaction -> cancellationRepository.recordFailedAttemptAndCheckAbandoned(
                    cancellation.id(), properties.scheduling().maxAttempts(), Instant.now()));
            if (Boolean.TRUE.equals(abandoned)) {
                log.warn("Gave up cancelling calendar event of cancellation {}", cancellation.id());
            }
        }
    }

    private void abandon(CalendarEventCancellation cancellation, String reason) {
        transactionTemplate.executeWithoutResult(transaction ->
                cancellationRepository.finish(cancellation.id(), CancellationResult.ABANDONED, Instant.now()));
        log.warn("Calendar event of cancellation {} is left in the calendar: {}", cancellation.id(), reason);
    }
}
