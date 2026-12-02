package com.candidate_manager.shared.integration;

import java.time.Instant;
import java.util.UUID;

public record MeetingInvitation(UUID meetingKey, String subject, String description, Instant start, Instant end,
                                String attendeeEmail, String attendeeName) {

    @Override
    public String toString() {
        return "MeetingInvitation[meetingKey=%s, start=%s, end=%s]".formatted(meetingKey, start, end);
    }
}
