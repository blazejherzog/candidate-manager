package com.candidate_manager.notification.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "email-notifications")
public record EmailNotificationProperties(Duration collectWindow, int recipientsPerRun, int maxAttempts,
                                          Duration claimDuration, Duration retention, String from, String frontendUrl) {
}
