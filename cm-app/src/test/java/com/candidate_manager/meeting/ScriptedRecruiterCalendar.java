package com.candidate_manager.meeting;

import com.candidate_manager.shared.integration.BusyPeriod;
import com.candidate_manager.shared.integration.CalendarAvailability;
import com.candidate_manager.shared.integration.CalendarMeeting;
import com.candidate_manager.shared.integration.CalendarStatus;
import com.candidate_manager.shared.integration.MeetingInvitation;
import com.candidate_manager.shared.integration.RecruiterCalendar;
import com.candidate_manager.shared.integration.WorkingHours;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class ScriptedRecruiterCalendar implements RecruiterCalendar {

    private final Map<UUID, ScriptedAccount> accounts = new ConcurrentHashMap<>();

    public ScriptedAccount connect(UUID recruiterUserId) {
        ScriptedAccount account = new ScriptedAccount();
        accounts.put(recruiterUserId, account);
        return account;
    }

    @Override
    public CalendarStatus statusOf(UUID recruiterUserId) {
        ScriptedAccount account = accounts.get(recruiterUserId);
        return account == null ? CalendarStatus.NOT_CONNECTED : account.status;
    }

    @Override
    public CalendarAvailability availability(UUID recruiterUserId, Instant from, Instant to) {
        ScriptedAccount account = accounts.get(recruiterUserId);
        account.failIfScripted();
        return new CalendarAvailability(account.busyPeriods.stream().filter(busy -> busy.overlaps(from, to)).toList(),
                Optional.ofNullable(account.workingHours));
    }

    @Override
    public CalendarMeeting createMeeting(UUID recruiterUserId, MeetingInvitation invitation) {
        ScriptedAccount account = accounts.get(recruiterUserId);
        account.failIfScripted();
        account.invitations.add(invitation);
        account.busyPeriods.add(new BusyPeriod(invitation.start(), invitation.end(), invitation.meetingKey()));
        return new CalendarMeeting("event-" + invitation.meetingKey(), "https://teams.example/" + invitation.meetingKey());
    }

    @Override
    public void cancelMeeting(UUID recruiterUserId, String calendarEventId, String comment) {
        ScriptedAccount account = accounts.get(recruiterUserId);
        account.failIfScripted();
        account.cancellations.add(new ScriptedCancellation(calendarEventId, comment));
        account.busyPeriods.removeIf(busy -> busy.meetingKey() != null && calendarEventId.equals("event-" + busy.meetingKey()));
    }

    public record ScriptedCancellation(String calendarEventId, String comment) {
    }

    public static class ScriptedAccount {

        private final List<BusyPeriod> busyPeriods = new CopyOnWriteArrayList<>();
        private final List<MeetingInvitation> invitations = new CopyOnWriteArrayList<>();
        private final List<ScriptedCancellation> cancellations = new CopyOnWriteArrayList<>();
        private volatile CalendarStatus status = CalendarStatus.CONNECTED;
        private volatile WorkingHours workingHours;
        private volatile RuntimeException failure;

        public ScriptedAccount busy(Instant start, Instant end) {
            busyPeriods.add(new BusyPeriod(start, end, null));
            return this;
        }

        public ScriptedAccount ownMeeting(Instant start, Instant end, UUID meetingKey) {
            busyPeriods.add(new BusyPeriod(start, end, meetingKey));
            return this;
        }

        public ScriptedAccount workingHours(WorkingHours hours) {
            workingHours = hours;
            return this;
        }

        public ScriptedAccount failWith(RuntimeException scriptedFailure) {
            failure = scriptedFailure;
            return this;
        }

        public ScriptedAccount status(CalendarStatus scriptedStatus) {
            status = scriptedStatus;
            return this;
        }

        public List<MeetingInvitation> invitations() {
            return List.copyOf(invitations);
        }

        public List<ScriptedCancellation> cancellations() {
            return List.copyOf(cancellations);
        }

        private void failIfScripted() {
            RuntimeException scriptedFailure = failure;
            if (scriptedFailure != null) {
                throw scriptedFailure;
            }
        }
    }
}
