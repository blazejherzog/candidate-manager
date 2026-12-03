package com.candidate_manager.integration.calendar;

import com.candidate_manager.shared.integration.BusyPeriod;
import com.candidate_manager.shared.integration.CalendarMeeting;
import com.candidate_manager.shared.integration.CalendarReconnectRequiredException;
import com.candidate_manager.shared.integration.CalendarUnavailableException;
import com.candidate_manager.shared.integration.MeetingInvitation;
import com.candidate_manager.shared.integration.WorkingHours;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MicrosoftGraphClientTest {

    static final MicrosoftProperties PROPERTIES = new MicrosoftProperties("client-id", "client-secret", "common",
            "http://localhost:5173/calendar/callback", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            URI.create("https://login.example.com"), URI.create("https://graph.example.com/v1.0"), Duration.ofMinutes(10));
    private static final String TOKEN = "access-token";

    private MockRestServiceServer server;
    private MicrosoftGraphClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new MicrosoftGraphClient(builder, PROPERTIES, new ObjectMapper());
    }

    @Test
    void readsBusyPeriodsInUtcFromAllPagesAndSkipsFreeAndCancelledEvents() {
        UUID ownMeeting = UUID.randomUUID();
        server.expect(requestTo(containsString("/v1.0/me/calendarView?startDateTime=2026-12-07T08:00:00Z")))
                .andExpect(header("Authorization", "Bearer " + TOKEN))
                .andExpect(header("Prefer", "outlook.timezone=\"UTC\""))
                .andRespond(withSuccess("""
                        {"value": [
                          {"start": {"dateTime": "2026-12-07T09:00:00.0000000"}, "end": {"dateTime": "2026-12-07T10:00:00.0000000"}, "showAs": "busy", "isCancelled": false},
                          {"start": {"dateTime": "2026-12-07T11:00:00.0000000"}, "end": {"dateTime": "2026-12-07T12:00:00.0000000"}, "showAs": "free", "isCancelled": false},
                          {"start": {"dateTime": "2026-12-07T12:00:00.0000000"}, "end": {"dateTime": "2026-12-07T13:00:00.0000000"}, "showAs": "busy", "isCancelled": true}
                        ], "@odata.nextLink": "https://graph.example.com/v1.0/me/calendarView?page=2"}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://graph.example.com/v1.0/me/calendarView?page=2"))
                .andRespond(withSuccess("""
                        {"value": [{"start": {"dateTime": "2026-12-08T07:30:00.0000000"}, "end": {"dateTime": "2026-12-08T08:00:00.0000000"},
                                    "showAs": "tentative", "isCancelled": false, "transactionId": "%s"}]}
                        """.formatted(ownMeeting), MediaType.APPLICATION_JSON));

        List<BusyPeriod> busy = client.busyPeriods(TOKEN, Instant.parse("2026-12-07T08:00:00Z"), Instant.parse("2026-12-09T08:00:00Z"));

        assertThat(busy).containsExactly(
                new BusyPeriod(Instant.parse("2026-12-07T09:00:00Z"), Instant.parse("2026-12-07T10:00:00Z"), null),
                new BusyPeriod(Instant.parse("2026-12-08T07:30:00Z"), Instant.parse("2026-12-08T08:00:00Z"), ownMeeting));
        server.verify();
    }

    @Test
    void readsWorkingHoursWithWindowsTimeZone() {
        server.expect(requestTo("https://graph.example.com/v1.0/me/mailboxSettings/workingHours"))
                .andRespond(withSuccess("""
                        {"daysOfWeek": ["monday", "tuesday"], "startTime": "08:00:00.0000000", "endTime": "16:30:00.0000000",
                         "timeZone": {"name": "Central European Standard Time"}}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.workingHours(TOKEN)).contains(new WorkingHours(
                java.util.EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY), LocalTime.of(8, 0), LocalTime.of(16, 30), ZoneId.of("Europe/Warsaw")));
    }

    @Test
    void fallsBackWhenWorkingHoursAreNotAvailable() {
        server.expect(requestTo("https://graph.example.com/v1.0/me/mailboxSettings/workingHours"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThat(client.workingHours(TOKEN)).isEqualTo(Optional.empty());
    }

    @Test
    void createsTeamsMeetingWithCandidateAsAttendeeAndIdempotencyKey() {
        UUID meetingKey = UUID.randomUUID();
        server.expect(requestTo(containsString("/me/calendar?")))
                .andRespond(withSuccess("{\"allowedOnlineMeetingProviders\": [\"teamsForBusiness\"]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://graph.example.com/v1.0/me/events"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.transactionId").value(meetingKey.toString()))
                .andExpect(jsonPath("$.start.dateTime").value("2026-12-07T09:00"))
                .andExpect(jsonPath("$.start.timeZone").value("UTC"))
                .andExpect(jsonPath("$.attendees[0].emailAddress.address").value("jan@example.com"))
                .andExpect(jsonPath("$.isOnlineMeeting").value(true))
                .andRespond(withSuccess("{\"id\": \"event-1\", \"onlineMeeting\": {\"joinUrl\": \"https://teams.example/join\"}}",
                        MediaType.APPLICATION_JSON));

        CalendarMeeting meeting = client.createMeeting(TOKEN, invitation(meetingKey));

        assertThat(meeting).isEqualTo(new CalendarMeeting("event-1", "https://teams.example/join"));
        server.verify();
    }

    @Test
    void createsMeetingWithoutTeamsWhenAccountDoesNotAllowIt() {
        server.expect(requestTo(containsString("/me/calendar?")))
                .andRespond(withSuccess("{\"allowedOnlineMeetingProviders\": []}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://graph.example.com/v1.0/me/events"))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("isOnlineMeeting"))))
                .andRespond(withSuccess("{\"id\": \"event-2\"}", MediaType.APPLICATION_JSON));

        assertThat(client.createMeeting(TOKEN, invitation(UUID.randomUUID()))).isEqualTo(new CalendarMeeting("event-2", null));
    }

    @Test
    void asksForReconnectionWhenAccessIsRejectedAndReportsOtherFailuresAsUnavailable() {
        server.expect(requestTo(containsString("/me?"))).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        server.expect(requestTo(containsString("/me?"))).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.accountEmail(TOKEN)).isInstanceOf(CalendarReconnectRequiredException.class);
        assertThatThrownBy(() -> client.accountEmail(TOKEN))
                .isInstanceOf(CalendarUnavailableException.class)
                .isNotInstanceOf(CalendarReconnectRequiredException.class);
    }

    @Test
    void cancelsEventWithCommentAndTreatsMissingEventAsCancelled() {
        server.expect(requestTo("https://graph.example.com/v1.0/me/events/AAMk%2Fevent=/cancel"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer " + TOKEN))
                .andExpect(jsonPath("$.comment").value("Rozmowa została odwołana."))
                .andRespond(withStatus(HttpStatus.ACCEPTED));
        server.expect(requestTo("https://graph.example.com/v1.0/me/events/gone/cancel"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        client.cancelMeeting(TOKEN, "AAMk/event=", "Rozmowa została odwołana.");
        client.cancelMeeting(TOKEN, "gone", "Rozmowa została odwołana.");

        server.verify();
    }

    @Test
    void reportsRejectedAndFailedCancellations() {
        server.expect(requestTo(containsString("/cancel"))).andRespond(withStatus(HttpStatus.FORBIDDEN));
        server.expect(requestTo(containsString("/cancel"))).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThatThrownBy(() -> client.cancelMeeting(TOKEN, "event-1", "Odwołana"))
                .isInstanceOf(CalendarReconnectRequiredException.class);
        assertThatThrownBy(() -> client.cancelMeeting(TOKEN, "event-1", "Odwołana"))
                .isInstanceOf(CalendarUnavailableException.class)
                .isNotInstanceOf(CalendarReconnectRequiredException.class);
    }

    private static MeetingInvitation invitation(UUID meetingKey) {
        return new MeetingInvitation(meetingKey, "Rozmowa", "Opis", Instant.parse("2026-12-07T09:00:00Z"),
                Instant.parse("2026-12-07T09:30:00Z"), "jan@example.com", "Jan Kowalski");
    }
}
