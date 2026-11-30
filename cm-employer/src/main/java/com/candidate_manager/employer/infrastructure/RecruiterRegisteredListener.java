package com.candidate_manager.employer.infrastructure;

import com.candidate_manager.employer.application.EmployerProfileService;
import com.candidate_manager.shared.config.messaging.consumer.IdempotentConsumer;
import com.candidate_manager.shared.event.RecruiterRegisteredEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
class RecruiterRegisteredListener {

    static final String QUEUE = "cm-employer.recruiter-registered";

    private final IdempotentConsumer idempotentConsumer;
    private final EmployerProfileService employerProfileService;

    @RabbitListener(queues = QUEUE)
    void createProfileForRegisteredRecruiter(RecruiterRegisteredEvent event) {
        boolean processed = idempotentConsumer.runOnce(event.eventId(), QUEUE, () ->
                employerProfileService.createProfile(event.userId(), event.email(), event.firstName(), event.lastName()));
        if (!processed) {
            log.info("Skipped already processed event {}", event.eventId());
        }
    }
}
