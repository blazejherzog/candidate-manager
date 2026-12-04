package com.candidate_manager.shared.config.messaging.operations.infrastructure;

import com.candidate_manager.shared.config.messaging.operations.application.MessagingMonitor;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "messaging.monitor.enabled", havingValue = "true", matchIfMissing = true)
class MessagingMonitorScheduler {

    private final MessagingMonitor messagingMonitor;

    @Scheduled(fixedDelayString = "${messaging.monitor.fixed-delay}")
    void run() {
        messagingMonitor.check();
    }
}
