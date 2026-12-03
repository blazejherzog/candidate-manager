package com.candidate_manager.integration.calendar;

import com.candidate_manager.shared.integration.CalendarAvailability;
import com.candidate_manager.shared.integration.CalendarMeeting;
import com.candidate_manager.shared.integration.CalendarStatus;
import com.candidate_manager.shared.integration.MeetingInvitation;
import com.candidate_manager.shared.integration.RecruiterCalendar;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class MicrosoftRecruiterCalendar implements RecruiterCalendar {

    private final CalendarConnectionService connectionService;
    private final MicrosoftGraphClient graphClient;

    @Override
    public CalendarStatus statusOf(UUID recruiterUserId) {
        return connectionService.status(recruiterUserId).status();
    }

    @Override
    public CalendarAvailability availability(UUID recruiterUserId, Instant from, Instant to) {
        String accessToken = connectionService.accessTokenFor(recruiterUserId);
        return new CalendarAvailability(graphClient.busyPeriods(accessToken, from, to), graphClient.workingHours(accessToken));
    }

    @Override
    public CalendarMeeting createMeeting(UUID recruiterUserId, MeetingInvitation invitation) {
        return graphClient.createMeeting(connectionService.accessTokenFor(recruiterUserId), invitation);
    }

    @Override
    public void cancelMeeting(UUID recruiterUserId, String calendarEventId, String comment) {
        graphClient.cancelMeeting(connectionService.accessTokenFor(recruiterUserId), calendarEventId, comment);
    }
}
