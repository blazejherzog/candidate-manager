package com.candidate_manager.meeting.application;

import com.candidate_manager.meeting.domain.MeetingProposal;
import com.candidate_manager.meeting.domain.MeetingSlot;
import com.candidate_manager.shared.event.MeetingCancelledEvent;
import com.candidate_manager.shared.event.MeetingNeedsNewSlotsEvent;
import com.candidate_manager.shared.event.MeetingParty;
import com.candidate_manager.shared.event.MeetingProposedEvent;
import com.candidate_manager.shared.event.MeetingRescheduleRequestedEvent;
import com.candidate_manager.shared.event.MeetingScheduledEvent;
import com.candidate_manager.shared.event.MeetingSlotTakenEvent;

import java.time.Instant;
import java.util.UUID;

final class MeetingEvents {

    private MeetingEvents() {
    }

    static MeetingProposedEvent proposed(MeetingProposal proposal, boolean rescheduled) {
        return new MeetingProposedEvent(UUID.randomUUID(), Instant.now(), proposal.getId(), proposal.getMatchId(),
                proposal.getHiringRequestId(), proposal.getCandidateUserId(), proposal.getPositionName(), proposal.getCompanyName(),
                rescheduled);
    }

    static MeetingScheduledEvent scheduled(MeetingProposal proposal) {
        Instant startsAt = proposal.chosenSlot().map(MeetingSlot::getStartsAt).orElseThrow();
        return new MeetingScheduledEvent(UUID.randomUUID(), Instant.now(), proposal.getId(), proposal.getMatchId(),
                proposal.getHiringRequestId(), proposal.getRecruiterUserId(), proposal.getCandidateUserId(), startsAt,
                proposal.getPositionName(), proposal.getCompanyName());
    }

    static MeetingSlotTakenEvent slotTaken(MeetingProposal proposal) {
        return new MeetingSlotTakenEvent(UUID.randomUUID(), Instant.now(), proposal.getId(), proposal.getMatchId(),
                proposal.getHiringRequestId(), proposal.getCandidateUserId(), proposal.getPositionName(), proposal.getCompanyName());
    }

    static MeetingNeedsNewSlotsEvent needsNewSlots(MeetingProposal proposal) {
        return new MeetingNeedsNewSlotsEvent(UUID.randomUUID(), Instant.now(), proposal.getId(), proposal.getMatchId(),
                proposal.getHiringRequestId(), proposal.getRecruiterUserId(), proposal.getPositionName(), proposal.getCompanyName());
    }

    static MeetingCancelledEvent cancelled(MeetingProposal proposal, MeetingParty cancelledBy) {
        return new MeetingCancelledEvent(UUID.randomUUID(), Instant.now(), proposal.getId(), proposal.getMatchId(),
                proposal.getHiringRequestId(), proposal.getRecruiterUserId(), proposal.getCandidateUserId(), cancelledBy,
                proposal.getPositionName(), proposal.getCompanyName());
    }

    static MeetingRescheduleRequestedEvent rescheduleRequested(MeetingProposal proposal) {
        return new MeetingRescheduleRequestedEvent(UUID.randomUUID(), Instant.now(), proposal.getId(), proposal.getMatchId(),
                proposal.getHiringRequestId(), proposal.getRecruiterUserId(), proposal.getPositionName(), proposal.getCompanyName());
    }
}
