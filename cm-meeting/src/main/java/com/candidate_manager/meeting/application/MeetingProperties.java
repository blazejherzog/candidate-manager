package com.candidate_manager.meeting.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "meeting")
public record MeetingProperties(int searchWorkingDays, int searchCalendarDays, Duration slotStep, int maxDaysAhead,
                                Scheduling scheduling) {

    public record Scheduling(int batchSize, int maxAttempts, Duration claimDuration) {
    }
}
