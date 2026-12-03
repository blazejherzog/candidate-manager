package com.candidate_manager.integration.calendar;

import com.candidate_manager.shared.integration.BusyPeriod;
import com.candidate_manager.shared.integration.CalendarMeeting;
import com.candidate_manager.shared.integration.CalendarReconnectRequiredException;
import com.candidate_manager.shared.integration.CalendarUnavailableException;
import com.candidate_manager.shared.integration.MeetingInvitation;
import com.candidate_manager.shared.integration.WorkingHours;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

@Slf4j
@Component
class MicrosoftGraphClient {

    private static final String UTC_TIME_ZONE_PREFERENCE = "outlook.timezone=\"UTC\"";
    private static final String TEAMS = "teamsForBusiness";
    private static final Set<String> FREE_STATES = Set.of("free", "workingElsewhere");
    private static final int PAGE_SIZE = 100;
    private static final Map<String, String> WINDOWS_TIME_ZONES = Map.of(
            "Central European Standard Time", "Europe/Warsaw",
            "Central Europe Standard Time", "Europe/Budapest",
            "W. Europe Standard Time", "Europe/Berlin",
            "Romance Standard Time", "Europe/Paris",
            "GMT Standard Time", "Europe/London",
            "FLE Standard Time", "Europe/Kiev",
            "UTC", "UTC");

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final URI graphUrl;

    MicrosoftGraphClient(RestClient.Builder restClientBuilder, MicrosoftProperties properties, ObjectMapper objectMapper) {
        this.restClient = restClientBuilder.build();
        this.objectMapper = objectMapper;
        this.graphUrl = properties.graphUrl();
    }

    String accountEmail(String accessToken) {
        JsonNode me = call(() -> get(accessToken, url("/me").queryParam("$select", "mail,userPrincipalName")));
        String mail = me.path("mail").asText(null);
        return mail != null ? mail : me.path("userPrincipalName").asText();
    }

    List<BusyPeriod> busyPeriods(String accessToken, Instant from, Instant to) {
        List<BusyPeriod> busyPeriods = new ArrayList<>();
        URI page = url("/me/calendarView")
                .queryParam("startDateTime", from.toString())
                .queryParam("endDateTime", to.toString())
                .queryParam("$select", "start,end,showAs,isCancelled,transactionId")
                .queryParam("$top", PAGE_SIZE)
                .build()
                .toUri();
        while (page != null) {
            URI currentPage = page;
            JsonNode response = call(() -> restClient.get()
                    .uri(currentPage)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .header("Prefer", UTC_TIME_ZONE_PREFERENCE)
                    .retrieve()
                    .body(JsonNode.class));
            for (JsonNode event : response.path("value")) {
                if (!event.path("isCancelled").asBoolean(false) && !FREE_STATES.contains(event.path("showAs").asText("busy"))) {
                    busyPeriods.add(new BusyPeriod(utcInstantOf(event.path("start")), utcInstantOf(event.path("end")),
                            meetingKeyOf(event.path("transactionId").asText(null))));
                }
            }
            String nextLink = response.path("@odata.nextLink").asText(null);
            page = nextLink == null ? null : URI.create(nextLink);
        }
        return busyPeriods;
    }

    Optional<WorkingHours> workingHours(String accessToken) {
        try {
            JsonNode hours = call(() -> get(accessToken, url("/me/mailboxSettings/workingHours")));
            Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
            hours.path("daysOfWeek").forEach(day -> days.add(DayOfWeek.valueOf(day.asText().toUpperCase(Locale.ROOT))));
            Optional<ZoneId> zone = zoneOf(hours.path("timeZone").path("name").asText(""));
            LocalTime start = LocalTime.parse(hours.path("startTime").asText());
            LocalTime end = LocalTime.parse(hours.path("endTime").asText());
            if (days.isEmpty() || zone.isEmpty() || !start.isBefore(end)) {
                return Optional.empty();
            }
            return Optional.of(new WorkingHours(days, start, end, zone.get()));
        } catch (CalendarUnavailableException | IllegalArgumentException | DateTimeException unusable) {
            log.info("Working hours of the calendar are not available: {}", unusable.getMessage());
            return Optional.empty();
        }
    }

    CalendarMeeting createMeeting(String accessToken, MeetingInvitation invitation) {
        JsonNode calendar = call(() -> get(accessToken, url("/me/calendar").queryParam("$select", "allowedOnlineMeetingProviders")));
        boolean teamsAllowed = false;
        for (JsonNode provider : calendar.path("allowedOnlineMeetingProviders")) {
            teamsAllowed |= TEAMS.equals(provider.asText());
        }
        ObjectNode event = eventOf(invitation, teamsAllowed);
        JsonNode created = call(() -> restClient.post()
                .uri(url("/me/events").build().toUri())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(event)
                .retrieve()
                .body(JsonNode.class));
        return new CalendarMeeting(created.path("id").asText(), created.path("onlineMeeting").path("joinUrl").asText(null));
    }

    void cancelMeeting(String accessToken, String calendarEventId, String comment) {
        try {
            restClient.post()
                    .uri(url("/me/events").pathSegment(calendarEventId, "cancel").build().encode().toUri())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.createObjectNode().put("comment", comment))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.NotFound alreadyGone) {
            log.info("Calendar event to cancel no longer exists");
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden rejected) {
            throw new CalendarReconnectRequiredException("Microsoft Graph rejected the access: " + rejected.getStatusCode());
        } catch (RestClientException failure) {
            throw new CalendarUnavailableException("Microsoft Graph call failed", failure);
        }
    }

    private ObjectNode eventOf(MeetingInvitation invitation, boolean teamsAllowed) {
        ObjectNode event = objectMapper.createObjectNode();
        event.put("subject", invitation.subject());
        event.putObject("body").put("contentType", "text").put("content", invitation.description());
        event.set("start", dateTimeOf(invitation.start()));
        event.set("end", dateTimeOf(invitation.end()));
        ArrayNode attendees = event.putArray("attendees");
        ObjectNode attendee = attendees.addObject();
        attendee.put("type", "required");
        attendee.putObject("emailAddress").put("address", invitation.attendeeEmail()).put("name", invitation.attendeeName());
        event.put("transactionId", invitation.meetingKey().toString());
        if (teamsAllowed) {
            event.put("isOnlineMeeting", true);
            event.put("onlineMeetingProvider", TEAMS);
        }
        return event;
    }

    private ObjectNode dateTimeOf(Instant instant) {
        return objectMapper.createObjectNode()
                .put("dateTime", LocalDateTime.ofInstant(instant, ZoneOffset.UTC).toString())
                .put("timeZone", "UTC");
    }

    private JsonNode get(String accessToken, UriComponentsBuilder uri) {
        return restClient.get()
                .uri(uri.build().toUri())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .retrieve()
                .body(JsonNode.class);
    }

    private UriComponentsBuilder url(String path) {
        return UriComponentsBuilder.fromUri(graphUrl).path(path);
    }

    private static JsonNode call(Supplier<JsonNode> request) {
        try {
            JsonNode response = request.get();
            if (response == null) {
                throw new CalendarUnavailableException("Microsoft Graph returned no body");
            }
            return response;
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden rejected) {
            throw new CalendarReconnectRequiredException("Microsoft Graph rejected the access: " + rejected.getStatusCode());
        } catch (RestClientException failure) {
            throw new CalendarUnavailableException("Microsoft Graph call failed", failure);
        }
    }

    private static Instant utcInstantOf(JsonNode dateTime) {
        return LocalDateTime.parse(dateTime.path("dateTime").asText()).toInstant(ZoneOffset.UTC);
    }

    private static UUID meetingKeyOf(String transactionId) {
        if (transactionId == null) {
            return null;
        }
        try {
            return UUID.fromString(transactionId);
        } catch (IllegalArgumentException notOurs) {
            return null;
        }
    }

    private static Optional<ZoneId> zoneOf(String name) {
        String zoneName = WINDOWS_TIME_ZONES.getOrDefault(name, name);
        try {
            return Optional.of(ZoneId.of(zoneName));
        } catch (DateTimeException unknown) {
            return Optional.empty();
        }
    }
}
