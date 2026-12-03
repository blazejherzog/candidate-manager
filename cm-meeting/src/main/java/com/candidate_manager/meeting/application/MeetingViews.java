package com.candidate_manager.meeting.application;

import com.candidate_manager.meeting.domain.MeetingStatus;
import com.candidate_manager.shared.event.MeetingParty;
import com.candidate_manager.shared.integration.CalendarStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class MeetingViews {

    private MeetingViews() {
    }

    public record MeetingView(UUID id, MeetingStatus status, int durationMinutes, List<MeetingSlotView> slots,
                              MeetingSlotView chosenSlot, boolean addedToCalendar, String joinUrl,
                              MeetingParty cancelledBy, Instant cancelledAt, String cancellationReason,
                              boolean rescheduleRequested, String rescheduleReason, long version) {
    }

    public record MeetingSlotView(UUID id, Instant startsAt, Instant endsAt, boolean available) {
    }

    public record FreeSlots(CalendarStatus calendarStatus, List<SlotTime> slots) {
    }

    public record SlotTime(Instant startsAt, Instant endsAt) {
    }

    public record MeetingProposalChange(int durationMinutes, List<Instant> slotStarts) {
    }
}
