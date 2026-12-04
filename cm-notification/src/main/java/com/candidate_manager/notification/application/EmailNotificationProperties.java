package com.candidate_manager.notification.application;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "email-notifications")
public record EmailNotificationProperties(Duration collectWindow, int recipientsPerRun, int maxAttempts,
                                          Duration claimDuration, Duration retention, @NotBlank String from,
                                          @NotBlank String frontendUrl) {
}
