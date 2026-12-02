package com.candidate_manager.meeting.domain;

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

    private static final Set<MeetingStatus> SLOTS_CHANGEABLE = Set.of(MeetingStatus.AWAITING_CANDIDATE, MeetingStatus.NEEDS_NEW_SLOTS);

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

    public void replaceSlots(int newDurationMinutes, List<Instant> slotStarts, String currentCompanyName, Instant now) {
        if (!SLOTS_CHANGEABLE.contains(status)) {
            throw new MeetingStateConflictException("The candidate already chose a date; the proposal cannot change");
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
        updatedAt = now;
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

    private void requireScheduling() {
        if (status != MeetingStatus.SCHEDULING) {
            throw new MeetingStateConflictException("The meeting is not being scheduled");
        }
    }

    private Duration duration() {
        return Duration.ofMinutes(durationMinutes);
    }
}
