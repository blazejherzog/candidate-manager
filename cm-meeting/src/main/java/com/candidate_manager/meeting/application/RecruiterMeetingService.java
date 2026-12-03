package com.candidate_manager.meeting.application;

import com.candidate_manager.meeting.application.MeetingViews.FreeSlots;
import com.candidate_manager.meeting.application.MeetingViews.MeetingProposalChange;
import com.candidate_manager.meeting.application.MeetingViews.MeetingView;
import com.candidate_manager.meeting.domain.MeetingParticipants;
import com.candidate_manager.meeting.domain.MeetingProposal;
import com.candidate_manager.meeting.domain.MeetingProposalRepository;
import com.candidate_manager.meeting.domain.MeetingStateConflictException;
import com.candidate_manager.meeting.domain.MeetingStatus;
import com.candidate_manager.meeting.domain.ScheduledCalendarEvent;
import com.candidate_manager.shared.event.MeetingParty;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.directory.ConfirmedMatch;
import com.candidate_manager.shared.directory.EmployerCard;
import com.candidate_manager.shared.directory.EmployerDirectory;
import com.candidate_manager.shared.directory.MatchDirectory;
import com.candidate_manager.shared.integration.CalendarAvailability;
import com.candidate_manager.shared.integration.CalendarReconnectRequiredException;
import com.candidate_manager.shared.integration.CalendarStatus;
import com.candidate_manager.shared.integration.CalendarUnavailableException;
import com.candidate_manager.shared.integration.RecruiterCalendar;
import com.candidate_manager.shared.integration.WorkingHours;
import com.candidate_manager.shared.web.InvalidFieldsException;
import com.candidate_manager.shared.web.InvalidFieldsException.FieldError;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecruiterMeetingService {

    public static final Set<Integer> DURATION_OPTIONS_MINUTES = Set.of(30, 45, 60);
    public static final int MAX_SLOTS = 5;
    private static final LocalTime DEFAULT_WORKING_DAY_START = LocalTime.of(9, 0);
    private static final LocalTime DEFAULT_WORKING_DAY_END = LocalTime.of(17, 0);

    private final MeetingProposalRepository proposalRepository;
    private final MatchDirectory matchDirectory;
    private final EmployerDirectory employerDirectory;
    private final RecruiterCalendar recruiterCalendar;
    private final EventPublisher eventPublisher;
    private final MeetingCalendarCleanup calendarCleanup;
    private final MeetingProperties properties;
    private final Clock businessClock;

    public FreeSlots freeSlots(UUID recruiterUserId, UUID matchId, int durationMinutes) {
        ownedMatch(recruiterUserId, matchId);
        requireDurationOption(durationMinutes);
        CalendarStatus calendarStatus = recruiterCalendar.statusOf(recruiterUserId);
        if (calendarStatus != CalendarStatus.CONNECTED) {
            return new FreeSlots(calendarStatus, List.of());
        }
        ZoneId zone = businessClock.getZone();
        LocalDate firstDay = LocalDate.now(businessClock).plusDays(1);
        LocalDate lastDay = firstDay.plusDays(properties.searchCalendarDays() - 1L);
        CalendarAvailability availability;
        try {
            availability = recruiterCalendar.availability(recruiterUserId, firstDay.atStartOfDay(zone).toInstant(),
                    lastDay.plusDays(1).atStartOfDay(zone).toInstant());
        } catch (CalendarReconnectRequiredException reconnectRequired) {
            return new FreeSlots(CalendarStatus.RECONNECT_REQUIRED, List.of());
        } catch (CalendarUnavailableException unavailable) {
            log.warn("Calendar of recruiter {} is unavailable: {}", recruiterUserId, unavailable.getMessage());
            throw new CalendarTemporarilyUnavailableException();
        }
        WorkingHours workingHours = availability.workingHours().orElseGet(() -> defaultWorkingHours(zone));
        return new FreeSlots(CalendarStatus.CONNECTED, FreeSlotFinder.find(workingHours, availability.busyPeriods(),
                Duration.ofMinutes(durationMinutes), properties.slotStep(), firstDay, lastDay, properties.searchWorkingDays()));
    }

    @Transactional(readOnly = true)
    public MeetingView find(UUID recruiterUserId, UUID matchId) {
        ownedMatch(recruiterUserId, matchId);
        return MeetingViewMapper.toView(proposalRepository.findByMatchId(matchId).orElseThrow(MeetingNotFoundException::new),
                Instant.now());
    }

    @Transactional
    public MeetingView propose(UUID recruiterUserId, UUID matchId, MeetingProposalChange change) {
        ConfirmedMatch match = ownedMatch(recruiterUserId, matchId);
        Instant now = Instant.now();
        validate(change, now);
        if (proposalRepository.existsByMatchId(matchId)) {
            throw new MeetingStateConflictException("Dates were already proposed for this match; change them instead");
        }
        MeetingProposal proposal = proposalRepository.saveAndFlush(new MeetingProposal(participantsOf(match),
                change.durationMinutes(), sorted(change.slotStarts()), now));
        eventPublisher.publish(MeetingEvents.proposed(proposal, false));
        log.info("Proposed {} meeting dates for match {}", proposal.getSlots().size(), matchId);
        return MeetingViewMapper.toView(proposal, now);
    }

    @Transactional
    public MeetingView replace(UUID recruiterUserId, UUID matchId, MeetingProposalChange change, long expectedVersion) {
        ownedMatch(recruiterUserId, matchId);
        Instant now = Instant.now();
        validate(change, now);
        MeetingProposal proposal = expectedProposal(matchId, expectedVersion);
        boolean rescheduled = proposal.getStatus() == MeetingStatus.SCHEDULED;
        Optional<ScheduledCalendarEvent> eventToCancel = proposal.replaceSlots(change.durationMinutes(), sorted(change.slotStarts()),
                companyNameOf(recruiterUserId), now);
        MeetingProposal saved = proposalRepository.saveAndFlush(proposal);
        calendarCleanup.cancelLater(saved, eventToCancel, MeetingCalendarCleanup.RESCHEDULED, null, now);
        eventPublisher.publish(MeetingEvents.proposed(saved, rescheduled));
        log.info("Replaced meeting dates of match {} (rescheduled: {})", matchId, rescheduled);
        return MeetingViewMapper.toView(saved, now);
    }

    @Transactional
    public MeetingView cancel(UUID recruiterUserId, UUID matchId, String reason, long expectedVersion) {
        ownedMatch(recruiterUserId, matchId);
        Instant now = Instant.now();
        MeetingProposal proposal = expectedProposal(matchId, expectedVersion);
        String normalizedReason = MeetingCalendarCleanup.normalizedReason(reason);
        Optional<ScheduledCalendarEvent> eventToCancel = proposal.cancel(MeetingParty.RECRUITER, normalizedReason, now);
        MeetingProposal saved = proposalRepository.saveAndFlush(proposal);
        calendarCleanup.cancelLater(saved, eventToCancel, MeetingCalendarCleanup.CANCELLED_BY_RECRUITER, normalizedReason, now);
        eventPublisher.publish(MeetingEvents.cancelled(saved, MeetingParty.RECRUITER));
        log.info("Recruiter cancelled the meeting of match {}", matchId);
        return MeetingViewMapper.toView(saved, now);
    }

    private MeetingProposal expectedProposal(UUID matchId, long expectedVersion) {
        MeetingProposal proposal = proposalRepository.findByMatchId(matchId).orElseThrow(MeetingNotFoundException::new);
        if (!proposal.hasVersion(expectedVersion)) {
            throw new ObjectOptimisticLockingFailureException(MeetingProposal.class, proposal.getId());
        }
        return proposal;
    }

    private ConfirmedMatch ownedMatch(UUID recruiterUserId, UUID matchId) {
        return matchDirectory.findConfirmedMatch(matchId)
                .filter(match -> match.recruiterUserId().equals(recruiterUserId))
                .orElseThrow(MeetingNotFoundException::new);
    }

    private MeetingParticipants participantsOf(ConfirmedMatch match) {
        return new MeetingParticipants(match.matchId(), match.hiringRequestId(), match.positionName(),
                match.recruiterUserId(), match.candidateId(), match.candidateUserId(), companyNameOf(match.recruiterUserId()));
    }

    private String companyNameOf(UUID recruiterUserId) {
        return employerDirectory.findEmployerOfRecruiter(recruiterUserId).map(EmployerCard::companyName).orElse(null);
    }

    private void validate(MeetingProposalChange change, Instant now) {
        requireDurationOption(change.durationMinutes());
        List<Instant> starts = sorted(change.slotStarts());
        Instant latestStart = now.plus(Duration.ofDays(properties.maxDaysAhead()));
        String problem = null;
        if (starts.isEmpty() || starts.size() > MAX_SLOTS) {
            problem = "propose from 1 to %d dates".formatted(MAX_SLOTS);
        } else if (new HashSet<>(starts).size() != starts.size()) {
            problem = "dates must be different";
        } else if (starts.stream().anyMatch(start -> !start.isAfter(now))) {
            problem = "dates must be in the future";
        } else if (starts.stream().anyMatch(start -> start.isAfter(latestStart))) {
            problem = "dates must be at most %d days ahead".formatted(properties.maxDaysAhead());
        } else if (overlap(starts, Duration.ofMinutes(change.durationMinutes()))) {
            problem = "dates must not overlap";
        }
        if (problem != null) {
            throw new InvalidFieldsException(List.of(new FieldError("slotStarts", problem)));
        }
    }

    private static void requireDurationOption(int durationMinutes) {
        if (!DURATION_OPTIONS_MINUTES.contains(durationMinutes)) {
            throw new InvalidFieldsException(List.of(new FieldError("durationMinutes", "must be 30, 45 or 60")));
        }
    }

    private static boolean overlap(List<Instant> sortedStarts, Duration duration) {
        for (int index = 1; index < sortedStarts.size(); index++) {
            if (sortedStarts.get(index - 1).plus(duration).isAfter(sortedStarts.get(index))) {
                return true;
            }
        }
        return false;
    }

    private static List<Instant> sorted(List<Instant> starts) {
        return starts.stream().sorted().toList();
    }

    private static WorkingHours defaultWorkingHours(ZoneId zone) {
        return new WorkingHours(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), DEFAULT_WORKING_DAY_START,
                DEFAULT_WORKING_DAY_END, zone);
    }
}
