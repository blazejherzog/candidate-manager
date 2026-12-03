package com.candidate_manager.meeting.domain;

import com.candidate_manager.shared.event.MeetingParty;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Getter
@Entity
@Table(name = "meeting_proposal")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MeetingProposal {

    private static final Set<MeetingStatus> SLOTS_CHANGEABLE = Set.of(MeetingStatus.AWAITING_CANDIDATE, MeetingStatus.NEEDS_NEW_SLOTS,
            MeetingStatus.SCHEDULED, MeetingStatus.CANCELLED);
    private static final Set<MeetingStatus> STARTING_OVER = Set.of(MeetingStatus.SCHEDULED, MeetingStatus.CANCELLED);

    @Id
    private UUID id;

    @Column(name = "match_id", nullable = false, updatable = false)
    private UUID matchId;

    @Column(name = "hiring_request_id", nullable = false, updatable = false)
    private UUID hiringRequestId;

    @Column(name = "recruiter_user_id", nullable = false, updatable = false)
    private UUID recruiterUserId;

    @Column(name = "candidate_id", nullable = false, updatable = false)
    private UUID candidateId;

    @Column(name = "candidate_user_id", nullable = false, updatable = false)
    private UUID candidateUserId;

    @Column(name = "position_name", nullable = false, updatable = false)
    private String positionName;

    @Column(name = "company_name")
    private String companyName;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MeetingStatus status;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "proposal_id", nullable = false)
    @OrderBy("startsAt")
    private List<MeetingSlot> slots = new ArrayList<>();

    @Column(name = "chosen_slot_id")
    private UUID chosenSlotId;

    @Column(name = "calendar_event_id")
    private String calendarEventId;

    @Column(name = "join_url")
    private String joinUrl;

    @Column(name = "scheduling_attempts", nullable = false)
    private int schedulingAttempts;

    @Column(name = "scheduling_claimed_until")
    private Instant schedulingClaimedUntil;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancelled_by")
    private MeetingParty cancelledBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancellation_reason")
    private String cancellationReason;

    @Column(name = "reschedule_requested_at")
    private Instant rescheduleRequestedAt;

    @Column(name = "reschedule_reason")
    private String rescheduleReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    public MeetingProposal(MeetingParticipants participants, int durationMinutes, List<Instant> slotStarts, Instant now) {
        this.id = UUID.randomUUID();
        this.matchId = participants.matchId();
        this.hiringRequestId = participants.hiringRequestId();
        this.recruiterUserId = participants.recruiterUserId();
        this.candidateId = participants.candidateId();
        this.candidateUserId = participants.candidateUserId();
        this.positionName = participants.positionName();
        this.companyName = participants.companyName();
        this.durationMinutes = durationMinutes;
        this.status = MeetingStatus.AWAITING_CANDIDATE;
        slotStarts.forEach(start -> slots.add(new MeetingSlot(start, start.plus(duration()))));
        this.createdAt = now;
        this.updatedAt = now;
    }

    public boolean hasVersion(long expectedVersion) {
        return version == expectedVersion;
    }

    public boolean isAddedToCalendar() {
        return calendarEventId != null;
    }

    public Optional<MeetingSlot> chosenSlot() {
        return slots.stream().filter(slot -> slot.getId().equals(chosenSlotId)).findFirst();
    }

    public Optional<ScheduledCalendarEvent> replaceSlots(int newDurationMinutes, List<Instant> slotStarts, String currentCompanyName,
                                                         Instant now) {
        if (!SLOTS_CHANGEABLE.contains(status)) {
            throw new MeetingStateConflictException("The candidate already chose a date; the proposal cannot change");
        }
        if (status == MeetingStatus.SCHEDULED) {
            requireNotStarted(now);
        }
        Optional<ScheduledCalendarEvent> eventToCancel = releaseCalendarEvent();
        if (STARTING_OVER.contains(status)) {
            chosenSlotId = null;
            slots.clear();
        }
        durationMinutes = newDurationMinutes;
        Map<Instant, MeetingSlot> keptSlots = slots.stream()
                .filter(slot -> slotStarts.contains(slot.getStartsAt()))
                .collect(Collectors.toMap(MeetingSlot::getStartsAt, Function.identity()));
        slots.removeIf(slot -> !keptSlots.containsKey(slot.getStartsAt()));
        keptSlots.values().forEach(slot -> slot.reschedule(slot.getStartsAt().plus(duration())));
        slotStarts.stream()
                .filter(start -> !keptSlots.containsKey(start))
                .forEach(start -> slots.add(new MeetingSlot(start, start.plus(duration()))));
        companyName = currentCompanyName;
        status = MeetingStatus.AWAITING_CANDIDATE;
        schedulingAttempts = 0;
        clearCancellation();
        clearRescheduleRequest();
        updatedAt = now;
        return eventToCancel;
    }

    public Optional<ScheduledCalendarEvent> cancel(MeetingParty party, String reason, Instant now) {
        requireScheduledAndNotStarted(now);
        Optional<ScheduledCalendarEvent> eventToCancel = releaseCalendarEvent();
        status = MeetingStatus.CANCELLED;
        cancelledBy = party;
        cancelledAt = now;
        cancellationReason = reason;
        updatedAt = now;
        return eventToCancel;
    }

    public Optional<ScheduledCalendarEvent> requestReschedule(String reason, Instant now) {
        requireScheduledAndNotStarted(now);
        Optional<ScheduledCalendarEvent> eventToCancel = releaseCalendarEvent();
        chosenSlot().ifPresent(MeetingSlot::markTaken);
        chosenSlotId = null;
        status = MeetingStatus.NEEDS_NEW_SLOTS;
        rescheduleRequestedAt = now;
        rescheduleReason = reason;
        updatedAt = now;
        return eventToCancel;
    }

    public void choose(UUID slotId, boolean scheduleWithoutCalendar, Instant now) {
        if (status != MeetingStatus.AWAITING_CANDIDATE) {
            throw new MeetingStateConflictException("A date was already chosen or the recruiter is preparing new dates");
        }
        MeetingSlot slot = slots.stream().filter(candidate -> candidate.getId().equals(slotId)).findFirst()
                .orElseThrow(() -> new MeetingStateConflictException("The date is not part of this proposal"));
        if (!slot.isAvailableAt(now)) {
            throw new MeetingStateConflictException("The date is no longer available");
        }
        chosenSlotId = slotId;
        status = scheduleWithoutCalendar ? MeetingStatus.SCHEDULED : MeetingStatus.SCHEDULING;
        updatedAt = now;
    }

    public void markScheduled(String newCalendarEventId, String newJoinUrl, Instant now) {
        requireScheduling();
        calendarEventId = newCalendarEventId;
        joinUrl = newJoinUrl;
        status = MeetingStatus.SCHEDULED;
        schedulingClaimedUntil = null;
        updatedAt = now;
    }

    public MeetingStatus markChosenSlotTaken(Instant now) {
        requireScheduling();
        chosenSlot().ifPresent(MeetingSlot::markTaken);
        chosenSlotId = null;
        status = slots.stream().anyMatch(slot -> slot.isAvailableAt(now))
                ? MeetingStatus.AWAITING_CANDIDATE
                : MeetingStatus.NEEDS_NEW_SLOTS;
        schedulingClaimedUntil = null;
        updatedAt = now;
        return status;
    }

    public boolean recordFailedSchedulingAttempt(int maxAttempts, Instant now) {
        requireScheduling();
        schedulingAttempts++;
        schedulingClaimedUntil = null;
        updatedAt = now;
        if (schedulingAttempts < maxAttempts) {
            return false;
        }
        chosenSlotId = null;
        status = MeetingStatus.NEEDS_NEW_SLOTS;
        return true;
    }

    private void requireScheduledAndNotStarted(Instant now) {
        if (status != MeetingStatus.SCHEDULED) {
            throw new MeetingStateConflictException("Only a scheduled meeting can be cancelled or moved");
        }
        requireNotStarted(now);
    }

    private void requireNotStarted(Instant now) {
        if (chosenSlot().map(slot -> !slot.getStartsAt().isAfter(now)).orElse(false)) {
            throw new MeetingStateConflictException("The meeting has already started");
        }
    }

    private Optional<ScheduledCalendarEvent> releaseCalendarEvent() {
        Optional<ScheduledCalendarEvent> event = Optional.ofNullable(calendarEventId)
                .map(eventId -> new ScheduledCalendarEvent(eventId, chosenSlotId));
        calendarEventId = null;
        joinUrl = null;
        return event;
    }

    private void clearCancellation() {
        cancelledBy = null;
        cancelledAt = null;
        cancellationReason = null;
    }

    private void clearRescheduleRequest() {
        rescheduleRequestedAt = null;
        rescheduleReason = null;
    }

    private void requireScheduling() {
        if (status != MeetingStatus.SCHEDULING) {
            throw new MeetingStateConflictException("The meeting is not being scheduled");
        }
    }

    private Duration duration() {
        return Duration.ofMinutes(durationMinutes);
    }
}
