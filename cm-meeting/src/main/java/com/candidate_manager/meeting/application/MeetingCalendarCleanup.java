package com.candidate_manager.meeting.application;

import com.candidate_manager.meeting.domain.MeetingProposal;
import com.candidate_manager.meeting.domain.ScheduledCalendarEvent;
import com.candidate_manager.meeting.infrastructure.MeetingCalendarCancellationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
@RequiredArgsConstructor
class MeetingCalendarCleanup {

    static final String CANCELLED_BY_RECRUITER = "Rozmowa została odwołana przez rekrutera.";
    static final String CANCELLED_BY_CANDIDATE = "Rozmowa została odwołana przez kandydata.";
    static final String RESCHEDULE_REQUESTED = "Kandydat poprosił o inny termin. Nowe terminy pojawią się w Candidate Manager.";
    static final String RESCHEDULED = "Termin rozmowy został zmieniony. Wybierz nowy termin w Candidate Manager.";

    private final MeetingCalendarCancellationRepository cancellationRepository;

    void cancelLater(MeetingProposal proposal, Optional<ScheduledCalendarEvent> event, String comment, String reason, Instant now) {
        event.ifPresent(scheduledEvent -> cancellationRepository.enqueue(proposal.getId(), proposal.getRecruiterUserId(),
                scheduledEvent, reason == null ? comment : comment + " Powód: " + reason, now));
    }

    static String normalizedReason(String reason) {
        return reason == null || reason.isBlank() ? null : reason.strip();
    }
}
