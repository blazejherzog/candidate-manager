package com.candidate_manager.notification.infrastructure;

import com.candidate_manager.notification.application.EmailNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "email-notifications.enabled", havingValue = "true", matchIfMissing = true)
class EmailNotificationScheduler {

    private final EmailNotificationService emailNotificationService;

    @Scheduled(fixedDelayString = "${email-notifications.fixed-delay}")
    void run() {
        emailNotificationService.sendPendingEmails();
    }
}
