package com.candidate_manager.auth.infrastructure;

import com.candidate_manager.auth.application.RegistrationRateLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "registration.rate-limit.cleanup.enabled", havingValue = "true", matchIfMissing = true)
class RegistrationAttemptCleanupScheduler {

    private final RegistrationRateLimiter registrationRateLimiter;

    @Scheduled(fixedDelayString = "${registration.rate-limit.cleanup.fixed-delay}")
    void run() {
        registrationRateLimiter.deleteExpiredWindows();
    }
}
