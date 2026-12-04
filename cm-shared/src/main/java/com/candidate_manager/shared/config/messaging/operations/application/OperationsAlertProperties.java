package com.candidate_manager.shared.config.messaging.operations.application;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "messaging.alerts")
public record OperationsAlertProperties(String recipient, @NotNull Duration outboxAgeThreshold,
                                        @NotNull Duration repeatInterval) {

    public boolean hasRecipient() {
        return recipient != null && !recipient.isBlank();
    }
}
