package com.candidate_manager.meeting.application;

import com.candidate_manager.meeting.application.MeetingViews.MeetingView;
import com.candidate_manager.meeting.domain.MeetingProposal;
import com.candidate_manager.meeting.domain.MeetingProposalRepository;
import com.candidate_manager.meeting.domain.MeetingStatus;
import com.candidate_manager.meeting.domain.ScheduledCalendarEvent;
import com.candidate_manager.shared.event.MeetingParty;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.directory.MatchDirectory;
import com.candidate_manager.shared.integration.CalendarStatus;
import com.candidate_manager.shared.integration.RecruiterCalendar;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CandidateMeetingService {

    private final MeetingProposalRepository proposalRepository;
    private final MatchDirectory matchDirectory;
    private final RecruiterCalendar recruiterCalendar;
    private final EventPublisher eventPublisher;
    private final MeetingCalendarCleanup calendarCleanup;

    @Transactional(readOnly = true)
    public MeetingView find(UUID candidateUserId, UUID matchId) {
        return MeetingViewMapper.toView(ownedProposal(candidateUserId, matchId), Instant.now());
    }

    @Transactional
    public MeetingView choose(UUID candidateUserId, UUID matchId, UUID slotId, long expectedVersion) {
        MeetingProposal proposal = expectedProposal(candidateUserId, matchId, expectedVersion);
        boolean calendarConnected = recruiterCalendar.statusOf(proposal.getRecruiterUserId()) == CalendarStatus.CONNECTED;
        Instant now = Instant.now();
        proposal.choose(slotId, !calendarConnected, now);
        MeetingProposal saved = proposalRepository.saveAndFlush(proposal);
        if (saved.getStatus() == MeetingStatus.SCHEDULED) {
            eventPublisher.publish(MeetingEvents.scheduled(saved));
        }
        log.info("Candidate chose a meeting date for match {}: {}", matchId, saved.getStatus());
        return MeetingViewMapper.toView(saved, now);
    }

    @Transactional
    public MeetingView cancel(UUID candidateUserId, UUID matchId, String reason, long expectedVersion) {
        MeetingProposal proposal = expectedProposal(candidateUserId, matchId, expectedVersion);
        Instant now = Instant.now();
        String normalizedReason = MeetingCalendarCleanup.normalizedReason(reason);
        Optional<ScheduledCalendarEvent> eventToCancel = proposal.cancel(MeetingParty.CANDIDATE, normalizedReason, now);
        MeetingProposal saved = proposalRepository.saveAndFlush(proposal);
        calendarCleanup.cancelLater(saved, eventToCancel, MeetingCalendarCleanup.CANCELLED_BY_CANDIDATE, normalizedReason, now);
        eventPublisher.publish(MeetingEvents.cancelled(saved, MeetingParty.CANDIDATE));
        log.info("Candidate cancelled the meeting of match {}", matchId);
        return MeetingViewMapper.toView(saved, now);
    }

    @Transactional
    public MeetingView requestReschedule(UUID candidateUserId, UUID matchId, String reason, long expectedVersion) {
        MeetingProposal proposal = expectedProposal(candidateUserId, matchId, expectedVersion);
        Instant now = Instant.now();
        String normalizedReason = MeetingCalendarCleanup.normalizedReason(reason);
        Optional<ScheduledCalendarEvent> eventToCancel = proposal.requestReschedule(normalizedReason, now);
        MeetingProposal saved = proposalRepository.saveAndFlush(proposal);
        calendarCleanup.cancelLater(saved, eventToCancel, MeetingCalendarCleanup.RESCHEDULE_REQUESTED, normalizedReason, now);
        eventPublisher.publish(MeetingEvents.rescheduleRequested(saved));
        log.info("Candidate asked for another date of the meeting of match {}", matchId);
        return MeetingViewMapper.toView(saved, now);
    }

    private MeetingProposal expectedProposal(UUID candidateUserId, UUID matchId, long expectedVersion) {
        MeetingProposal proposal = ownedProposal(candidateUserId, matchId);
        if (!proposal.hasVersion(expectedVersion)) {
            throw new ObjectOptimisticLockingFailureException(MeetingProposal.class, proposal.getId());
        }
        return proposal;
    }

    private MeetingProposal ownedProposal(UUID candidateUserId, UUID matchId) {
        matchDirectory.findConfirmedMatch(matchId)
                .filter(match -> match.candidateUserId().equals(candidateUserId))
                .orElseThrow(MeetingNotFoundException::new);
        return proposalRepository.findByMatchId(matchId).orElseThrow(MeetingNotFoundException::new);
    }
}
