package com.candidate_manager.notification.infrastructure;

import com.candidate_manager.notification.application.NotificationService;
import com.candidate_manager.notification.domain.NotificationType;
import com.candidate_manager.shared.config.messaging.consumer.IdempotentConsumer;
import com.candidate_manager.shared.event.CandidateInterestedEvent;
import com.candidate_manager.shared.event.EmployerVerificationDecidedEvent;
import com.candidate_manager.shared.event.MatchProposedEvent;
import com.candidate_manager.shared.event.MeetingCancelledEvent;
import com.candidate_manager.shared.event.MeetingNeedsNewSlotsEvent;
import com.candidate_manager.shared.event.MeetingParty;
import com.candidate_manager.shared.event.MeetingProposedEvent;
import com.candidate_manager.shared.event.MeetingRescheduleRequestedEvent;
import com.candidate_manager.shared.event.MeetingScheduledEvent;
import com.candidate_manager.shared.event.MeetingSlotTakenEvent;
import com.candidate_manager.shared.event.RecruiterRespondedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class NotificationEventListeners {

    static final String MATCH_PROPOSED_QUEUE = "cm-notification.match-proposed";
    static final String CANDIDATE_INTERESTED_QUEUE = "cm-notification.candidate-interested";
    static final String RECRUITER_RESPONDED_QUEUE = "cm-notification.recruiter-responded";
    static final String MEETING_PROPOSED_QUEUE = "cm-notification.meeting-proposed";
    static final String MEETING_SCHEDULED_QUEUE = "cm-notification.meeting-scheduled";
    static final String MEETING_SLOT_TAKEN_QUEUE = "cm-notification.meeting-slot-taken";
    static final String MEETING_NEEDS_NEW_SLOTS_QUEUE = "cm-notification.meeting-needs-new-slots";
    static final String MEETING_CANCELLED_QUEUE = "cm-notification.meeting-cancelled";
    static final String MEETING_RESCHEDULE_REQUESTED_QUEUE = "cm-notification.meeting-reschedule-requested";
    static final String EMPLOYER_VERIFICATION_DECIDED_QUEUE = "cm-notification.employer-verification-decided";

    private final IdempotentConsumer idempotentConsumer;
    private final NotificationService notificationService;

    @RabbitListener(queues = MATCH_PROPOSED_QUEUE)
    void notifyCandidateOfProposal(MatchProposedEvent event) {
        idempotentConsumer.runOnce(event.eventId(), MATCH_PROPOSED_QUEUE, () -> notificationService.notify(
                event.eventId(), event.candidateUserId(), NotificationType.MATCH_PROPOSED, event.matchId(),
                event.hiringRequestId(), event.positionName(), event.companyName()));
    }

    @RabbitListener(queues = CANDIDATE_INTERESTED_QUEUE)
    void notifyRecruiterOfInterest(CandidateInterestedEvent event) {
        idempotentConsumer.runOnce(event.eventId(), CANDIDATE_INTERESTED_QUEUE, () -> notificationService.notify(
                event.eventId(), event.recruiterUserId(), NotificationType.CANDIDATE_INTERESTED, event.matchId(),
                event.hiringRequestId(), event.positionName(), event.companyName()));
    }

    @RabbitListener(queues = RECRUITER_RESPONDED_QUEUE)
    void notifyCandidateOfAnswer(RecruiterRespondedEvent event) {
        NotificationType type = event.confirmed() ? NotificationType.RECRUITER_CONFIRMED : NotificationType.RECRUITER_DECLINED;
        idempotentConsumer.runOnce(event.eventId(), RECRUITER_RESPONDED_QUEUE, () -> notificationService.notify(
                event.eventId(), event.candidateUserId(), type, event.matchId(), event.hiringRequestId(),
                event.positionName(), event.companyName()));
    }

    @RabbitListener(queues = MEETING_PROPOSED_QUEUE)
    void notifyCandidateOfMeetingDates(MeetingProposedEvent event) {
        NotificationType type = event.rescheduled() ? NotificationType.MEETING_RESCHEDULED : NotificationType.MEETING_PROPOSED;
        idempotentConsumer.runOnce(event.eventId(), MEETING_PROPOSED_QUEUE, () -> notificationService.notify(
                event.eventId(), event.candidateUserId(), type, event.matchId(),
                event.hiringRequestId(), event.positionName(), event.companyName()));
    }

    @RabbitListener(queues = MEETING_SCHEDULED_QUEUE)
    void notifyBothSidesOfMeeting(MeetingScheduledEvent event) {
        idempotentConsumer.runOnce(event.eventId(), MEETING_SCHEDULED_QUEUE, () -> {
            notificationService.notify(event.eventId(), event.candidateUserId(), NotificationType.MEETING_SCHEDULED,
                    event.matchId(), event.hiringRequestId(), event.positionName(), event.companyName());
            notificationService.notify(event.eventId(), event.recruiterUserId(), NotificationType.MEETING_SCHEDULED,
                    event.matchId(), event.hiringRequestId(), event.positionName(), event.companyName());
        });
    }

    @RabbitListener(queues = MEETING_SLOT_TAKEN_QUEUE)
    void notifyCandidateOfTakenSlot(MeetingSlotTakenEvent event) {
        idempotentConsumer.runOnce(event.eventId(), MEETING_SLOT_TAKEN_QUEUE, () -> notificationService.notify(
                event.eventId(), event.candidateUserId(), NotificationType.MEETING_SLOT_TAKEN, event.matchId(),
                event.hiringRequestId(), event.positionName(), event.companyName()));
    }

    @RabbitListener(queues = MEETING_NEEDS_NEW_SLOTS_QUEUE)
    void notifyRecruiterOfMissingSlots(MeetingNeedsNewSlotsEvent event) {
        idempotentConsumer.runOnce(event.eventId(), MEETING_NEEDS_NEW_SLOTS_QUEUE, () -> notificationService.notify(
                event.eventId(), event.recruiterUserId(), NotificationType.MEETING_NEEDS_NEW_SLOTS, event.matchId(),
                event.hiringRequestId(), event.positionName(), event.companyName()));
    }

    @RabbitListener(queues = MEETING_CANCELLED_QUEUE)
    void notifyOtherSideOfCancellation(MeetingCancelledEvent event) {
        boolean cancelledByRecruiter = event.cancelledBy() == MeetingParty.RECRUITER;
        NotificationType type = cancelledByRecruiter
                ? NotificationType.MEETING_CANCELLED_BY_RECRUITER
                : NotificationType.MEETING_CANCELLED_BY_CANDIDATE;
        idempotentConsumer.runOnce(event.eventId(), MEETING_CANCELLED_QUEUE, () -> notificationService.notify(
                event.eventId(), cancelledByRecruiter ? event.candidateUserId() : event.recruiterUserId(), type,
                event.matchId(), event.hiringRequestId(), event.positionName(), event.companyName()));
    }

    @RabbitListener(queues = MEETING_RESCHEDULE_REQUESTED_QUEUE)
    void notifyRecruiterOfRescheduleRequest(MeetingRescheduleRequestedEvent event) {
        idempotentConsumer.runOnce(event.eventId(), MEETING_RESCHEDULE_REQUESTED_QUEUE, () -> notificationService.notify(
                event.eventId(), event.recruiterUserId(), NotificationType.MEETING_RESCHEDULE_REQUESTED, event.matchId(),
                event.hiringRequestId(), event.positionName(), event.companyName()));
    }

    @RabbitListener(queues = EMPLOYER_VERIFICATION_DECIDED_QUEUE)
    void notifyRecruiterOfVerification(EmployerVerificationDecidedEvent event) {
        NotificationType type = event.approved() ? NotificationType.EMPLOYER_VERIFIED : NotificationType.EMPLOYER_REJECTED;
        idempotentConsumer.runOnce(event.eventId(), EMPLOYER_VERIFICATION_DECIDED_QUEUE, () -> notificationService.notify(
                event.eventId(), event.recruiterUserId(), type, null, null, null, event.companyName()));
    }
}
