package com.candidate_manager.meeting.application;

import com.candidate_manager.meeting.domain.MeetingProposal;
import com.candidate_manager.meeting.domain.MeetingProposalRepository;
import com.candidate_manager.meeting.domain.MeetingSlot;
import com.candidate_manager.meeting.domain.MeetingStatus;
import com.candidate_manager.meeting.infrastructure.MeetingCalendarCancellationRepository;
import com.candidate_manager.meeting.infrastructure.MeetingSchedulingRepository;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.directory.CandidateContact;
import com.candidate_manager.shared.directory.CandidateDirectory;
import com.candidate_manager.shared.integration.CalendarMeeting;
import com.candidate_manager.shared.integration.CalendarReconnectRequiredException;
import com.candidate_manager.shared.integration.CalendarStatus;
import com.candidate_manager.shared.integration.MeetingInvitation;
import com.candidate_manager.shared.integration.RecruiterCalendar;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class MeetingSchedulingService {

    private final MeetingSchedulingRepository schedulingRepository;
    private final MeetingProposalRepository proposalRepository;
    private final MeetingCalendarCancellationRepository cancellationRepository;
    private final RecruiterCalendar recruiterCalendar;
    private final CandidateDirectory candidateDirectory;
    private final EventPublisher eventPublisher;
    private final MeetingProperties properties;
    private final TransactionTemplate transactionTemplate;

    public int scheduleChosenSlots() {
        Instant now = Instant.now();
        List<UUID> proposalIds = transactionTemplate.execute(transaction -> schedulingRepository.claimChosenSlots(
                properties.scheduling().batchSize(), now, now.plus(properties.scheduling().claimDuration())));
        proposalIds.forEach(this::schedule);
        return proposalIds.size();
    }

    private void schedule(UUID proposalId) {
        Optional<SchedulingTask> task = transactionTemplate.execute(transaction -> proposalRepository.findById(proposalId)
                .filter(proposal -> proposal.getStatus() == MeetingStatus.SCHEDULING)
                .flatMap(proposal -> SchedulingTask.of(proposal, cancellationRepository.pendingMeetingKeysOf(proposal.getRecruiterUserId()))));
        if (task.isEmpty()) {
            return;
        }
        SchedulingOutcome outcome = outcomeOf(task.get());
        transactionTemplate.executeWithoutResult(transaction -> apply(task.get(), outcome));
    }

    private SchedulingOutcome outcomeOf(SchedulingTask task) {
        try {
            if (recruiterCalendar.statusOf(task.recruiterUserId()) != CalendarStatus.CONNECTED) {
                return SchedulingOutcome.withoutCalendar();
            }
            boolean slotTaken = recruiterCalendar.availability(task.recruiterUserId(), task.startsAt(), task.endsAt())
                    .busyPeriods().stream()
                    .anyMatch(busy -> !task.isOwnMeeting(busy.meetingKey()) && busy.overlaps(task.startsAt(), task.endsAt()));
            if (slotTaken) {
                return SchedulingOutcome.slotTaken();
            }
            CandidateContact candidate = candidateDirectory.findContactsByCandidateId(List.of(task.candidateId())).get(task.candidateId());
            if (candidate == null) {
                return SchedulingOutcome.withoutCalendar();
            }
            CalendarMeeting meeting = recruiterCalendar.createMeeting(task.recruiterUserId(), invitationOf(task, candidate));
            return SchedulingOutcome.scheduled(meeting);
        } catch (CalendarReconnectRequiredException reconnectRequired) {
            log.warn("Meeting {} is scheduled without the calendar: {}", task.proposalId(), reconnectRequired.getMessage());
            return SchedulingOutcome.withoutCalendar();
        } catch (RuntimeException failure) {
            log.warn("Scheduling meeting {} failed: {}", task.proposalId(), failure.getMessage());
            return SchedulingOutcome.failed();
        }
    }

    private void apply(SchedulingTask task, SchedulingOutcome outcome) {
        MeetingProposal proposal = proposalRepository.findById(task.proposalId()).orElseThrow();
        if (proposal.getStatus() != MeetingStatus.SCHEDULING || !task.chosenSlotId().equals(proposal.getChosenSlotId())) {
            return;
        }
        Instant now = Instant.now();
        switch (outcome.result()) {
            case SCHEDULED -> {
                proposal.markScheduled(outcome.meeting().map(CalendarMeeting::calendarEventId).orElse(null),
                        outcome.meeting().map(CalendarMeeting::joinUrl).orElse(null), now);
                eventPublisher.publish(MeetingEvents.scheduled(proposal));
                log.info("Scheduled meeting {} (added to calendar: {})", proposal.getId(), proposal.isAddedToCalendar());
            }
            case SLOT_TAKEN -> {
                MeetingStatus status = proposal.markChosenSlotTaken(now);
                eventPublisher.publish(status == MeetingStatus.AWAITING_CANDIDATE
                        ? MeetingEvents.slotTaken(proposal)
                        : MeetingEvents.needsNewSlots(proposal));
                log.info("Chosen date of meeting {} is taken, now {}", proposal.getId(), status);
            }
            case FAILED -> {
                if (proposal.recordFailedSchedulingAttempt(properties.scheduling().maxAttempts(), now)) {
                    eventPublisher.publish(MeetingEvents.needsNewSlots(proposal));
                    log.warn("Gave up scheduling meeting {} after {} attempts", proposal.getId(), proposal.getSchedulingAttempts());
                }
            }
        }
        proposalRepository.saveAndFlush(proposal);
    }

    private static MeetingInvitation invitationOf(SchedulingTask task, CandidateContact candidate) {
        String candidateName = candidate.firstName() + " " + candidate.lastName();
        return new MeetingInvitation(
                task.chosenSlotId(),
                "Rozmowa rekrutacyjna: " + task.positionName(),
                "Rozmowa z kandydatem %s na stanowisko %s, umówiona w Candidate Manager.".formatted(candidateName, task.positionName()),
                task.startsAt(),
                task.endsAt(),
                candidate.email(),
                candidateName);
    }

    private record SchedulingTask(UUID proposalId, UUID recruiterUserId, UUID candidateId, UUID chosenSlotId,
                                  Instant startsAt, Instant endsAt, String positionName, Set<UUID> cancelledMeetingKeys) {

        static Optional<SchedulingTask> of(MeetingProposal proposal, Set<UUID> cancelledMeetingKeys) {
            return proposal.chosenSlot().map(slot -> new SchedulingTask(proposal.getId(), proposal.getRecruiterUserId(),
                    proposal.getCandidateId(), slot.getId(), slot.getStartsAt(), slot.getEndsAt(), proposal.getPositionName(),
                    cancelledMeetingKeys));
        }

        boolean isOwnMeeting(UUID meetingKey) {
            return meetingKey != null && (chosenSlotId.equals(meetingKey) || cancelledMeetingKeys.contains(meetingKey));
        }
    }

    private enum SchedulingResult {
        SCHEDULED,
        SLOT_TAKEN,
        FAILED
    }

    private record SchedulingOutcome(SchedulingResult result, Optional<CalendarMeeting> meeting) {

        static SchedulingOutcome scheduled(CalendarMeeting meeting) {
            return new SchedulingOutcome(SchedulingResult.SCHEDULED, Optional.of(meeting));
        }

        static SchedulingOutcome withoutCalendar() {
            return new SchedulingOutcome(SchedulingResult.SCHEDULED, Optional.empty());
        }

        static SchedulingOutcome slotTaken() {
            return new SchedulingOutcome(SchedulingResult.SLOT_TAKEN, Optional.empty());
        }

        static SchedulingOutcome failed() {
            return new SchedulingOutcome(SchedulingResult.FAILED, Optional.empty());
        }
    }
}
