package com.candidate_manager.meeting.application;

import com.candidate_manager.meeting.application.MeetingViews.MeetingSlotView;
import com.candidate_manager.meeting.application.MeetingViews.MeetingView;
import com.candidate_manager.meeting.domain.MeetingProposal;
import com.candidate_manager.meeting.domain.MeetingSlot;

import java.time.Instant;

final class MeetingViewMapper {

    private MeetingViewMapper() {
    }

    static MeetingView toView(MeetingProposal proposal, Instant now) {
        return new MeetingView(
                proposal.getId(),
                proposal.getStatus(),
                proposal.getDurationMinutes(),
                proposal.getSlots().stream().map(slot -> toView(slot, now)).toList(),
                proposal.chosenSlot().map(slot -> toView(slot, now)).orElse(null),
                proposal.isAddedToCalendar(),
                proposal.getJoinUrl(),
                proposal.getCancelledBy(),
                proposal.getCancelledAt(),
                proposal.getCancellationReason(),
                proposal.getRescheduleRequestedAt() != null,
                proposal.getRescheduleReason(),
                proposal.getVersion());
    }

    private static MeetingSlotView toView(MeetingSlot slot, Instant now) {
        return new MeetingSlotView(slot.getId(), slot.getStartsAt(), slot.getEndsAt(), slot.isAvailableAt(now));
    }
}
