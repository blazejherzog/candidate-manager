package com.candidate_manager.meeting.domain;

import java.util.UUID;

public record ScheduledCalendarEvent(String calendarEventId, UUID meetingKey) {
}
