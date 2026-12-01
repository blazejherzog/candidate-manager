package com.candidate_manager.matching.infrastructure;

import com.candidate_manager.matching.application.MatchingService;
import com.candidate_manager.shared.config.messaging.consumer.IdempotentConsumer;
import com.candidate_manager.shared.event.CandidateProfileChangedEvent;
import com.candidate_manager.shared.event.HiringRequestClosedEvent;
import com.candidate_manager.shared.event.HiringRequestPublishedEvent;
import com.candidate_manager.shared.event.SkillMergedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class MatchingEventListeners {

    static final String CANDIDATE_PROFILE_CHANGED_QUEUE = "cm-matching.candidate-profile-changed";
    static final String HIRING_REQUEST_PUBLISHED_QUEUE = "cm-matching.hiring-request-published";
    static final String HIRING_REQUEST_CLOSED_QUEUE = "cm-matching.hiring-request-closed";
    static final String SKILL_MERGED_QUEUE = "cm-matching.skill-merged";

    private final IdempotentConsumer idempotentConsumer;
    private final MatchingService matchingService;

    @RabbitListener(queues = CANDIDATE_PROFILE_CHANGED_QUEUE)
    void matchChangedCandidate(CandidateProfileChangedEvent event) {
        idempotentConsumer.runOnce(event.eventId(), CANDIDATE_PROFILE_CHANGED_QUEUE,
                () -> matchingService.onCandidateProfileChanged(event));
    }

    @RabbitListener(queues = HIRING_REQUEST_PUBLISHED_QUEUE)
    void matchPublishedRequest(HiringRequestPublishedEvent event) {
        idempotentConsumer.runOnce(event.eventId(), HIRING_REQUEST_PUBLISHED_QUEUE,
                () -> matchingService.onHiringRequestPublished(event));
    }

    @RabbitListener(queues = HIRING_REQUEST_CLOSED_QUEUE)
    void stopMatchingClosedRequest(HiringRequestClosedEvent event) {
        idempotentConsumer.runOnce(event.eventId(), HIRING_REQUEST_CLOSED_QUEUE,
                () -> matchingService.onHiringRequestClosed(event));
    }

    @RabbitListener(queues = SKILL_MERGED_QUEUE)
    void rematchAfterSkillMerge(SkillMergedEvent event) {
        idempotentConsumer.runOnce(event.eventId(), SKILL_MERGED_QUEUE, () -> matchingService.onSkillMerged(event));
    }
}
