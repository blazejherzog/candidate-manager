package com.candidate_manager.notification.infrastructure;

import com.candidate_manager.notification.application.NotificationService;
import com.candidate_manager.notification.domain.NotificationType;
import com.candidate_manager.shared.config.messaging.consumer.IdempotentConsumer;
import com.candidate_manager.shared.event.CandidateInterestedEvent;
import com.candidate_manager.shared.event.MatchProposedEvent;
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
}
