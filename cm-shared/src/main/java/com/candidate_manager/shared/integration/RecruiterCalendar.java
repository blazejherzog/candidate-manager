package com.candidate_manager.shared.integration;

import java.time.Instant;
import java.util.UUID;

public interface RecruiterCalendar {

    CalendarStatus statusOf(UUID recruiterUserId);

    CalendarAvailability availability(UUID recruiterUserId, Instant from, Instant to);

    CalendarMeeting createMeeting(UUID recruiterUserId, MeetingInvitation invitation);

    void cancelMeeting(UUID recruiterUserId, String calendarEventId, String comment);
}
