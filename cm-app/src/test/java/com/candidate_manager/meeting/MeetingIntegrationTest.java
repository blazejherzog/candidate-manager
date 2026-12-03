package com.candidate_manager.meeting;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.matching.MatchingTestData;
import com.candidate_manager.matching.MatchingTestData.ProfileSpec;
import com.candidate_manager.matching.MatchingTestData.RequestSpec;
import com.candidate_manager.meeting.ScriptedRecruiterCalendar.ScriptedAccount;
import com.candidate_manager.meeting.ScriptedRecruiterCalendar.ScriptedCancellation;
import com.candidate_manager.meeting.application.CandidateMeetingService;
import com.candidate_manager.meeting.application.MeetingCalendarCancellationService;
import com.candidate_manager.meeting.application.MeetingSchedulingService;
import com.candidate_manager.meeting.domain.MeetingStateConflictException;
import com.candidate_manager.meeting.infrastructure.MeetingCalendarCancellationRepository;
import com.candidate_manager.meeting.infrastructure.MeetingSchedulingRepository;
import com.candidate_manager.shared.integration.CalendarReconnectRequiredException;
import com.candidate_manager.shared.integration.CalendarStatus;
import com.candidate_manager.shared.integration.CalendarUnavailableException;
import com.candidate_manager.shared.integration.MeetingInvitation;
import com.candidate_manager.shared.integration.WorkingHours;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static com.candidate_manager.matching.MatchingTestData.KRAKOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MeetingIntegrationTest {

    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    private static final int MAX_SCHEDULING_ATTEMPTS = 10;

    @Autowired
    private MatchingTestData data;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ScriptedRecruiterCalendar calendar;

    @Autowired
    private MeetingSchedulingService schedulingService;

    @Autowired
    private MeetingSchedulingRepository schedulingRepository;

    @Autowired
    private CandidateMeetingService candidateMeetingService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private MeetingCalendarCancellationService calendarCancellationService;

    @Autowired
    private MeetingCalendarCancellationRepository cancellationRepository;

    @Test
    void proposesFreeDatesFromCalendarAndSendsInvitationForChosenDate() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount account = calendar.connect(scenario.recruiter())
                .workingHours(new WorkingHours(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), LocalTime.of(9, 0), LocalTime.of(12, 0), WARSAW))
                .busy(at(day, 10, 0), at(day, 11, 0));

        JsonNode freeSlots = json(mockMvc.perform(get(recruiterMeeting(scenario) + "/free-slots").param("durationMinutes", "60")
                        .with(recruiter(scenario.recruiter())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calendarStatus").value("CONNECTED")));
        assertThat(startsOf(freeSlots.path("slots")).stream().filter(start -> !start.isAfter(at(day, 23, 0))).toList())
                .containsExactly(at(day, 9, 0), at(day, 11, 0));

        propose(scenario, 60, at(day, 9, 0), at(day, 11, 0))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AWAITING_CANDIDATE"));
        awaitNotification(scenario.candidate(), "MEETING_PROPOSED");
        JsonNode meeting = json(mockMvc.perform(get(candidateMeeting(scenario)).with(candidate(scenario.candidate())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[0].available").value(true)));

        choose(scenario, meeting.at("/slots/1/id").asText(), meeting.path("version").asLong())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCHEDULING"));
        schedulingService.scheduleChosenSlots();

        mockMvc.perform(get(candidateMeeting(scenario)).with(candidate(scenario.candidate())))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.addedToCalendar").value(true))
                .andExpect(jsonPath("$.joinUrl").isNotEmpty())
                .andExpect(jsonPath("$.chosenSlot.startsAt").value(at(day, 11, 0).toString()));
        MeetingInvitation invitation = account.invitations().getFirst();
        assertThat(invitation.attendeeEmail()).isEqualTo(scenario.candidate() + "@example.com");
        assertThat(invitation.start()).isEqualTo(at(day, 11, 0));
        assertThat(invitation.end()).isEqualTo(at(day, 12, 0));
        awaitNotification(scenario.candidate(), "MEETING_SCHEDULED");
        awaitNotification(scenario.recruiter(), "MEETING_SCHEDULED");
    }

    @Test
    void schedulesInAppAtOnceWhenRecruiterHasNoCalendar() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();

        mockMvc.perform(get(recruiterMeeting(scenario) + "/free-slots").param("durationMinutes", "30").with(recruiter(scenario.recruiter())))
                .andExpect(jsonPath("$.calendarStatus").value("NOT_CONNECTED"))
                .andExpect(jsonPath("$.slots").isEmpty());
        JsonNode meeting = json(propose(scenario, 30, at(day, 14, 0)).andExpect(status().isCreated()));

        choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.addedToCalendar").value(false));
        awaitNotification(scenario.recruiter(), "MEETING_SCHEDULED");
    }

    @Test
    void offersRemainingDatesWhenChosenDateWasTakenAndAsksRecruiterWhenNoneIsLeft() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount account = calendar.connect(scenario.recruiter());
        JsonNode meeting = json(propose(scenario, 45, at(day, 9, 0), at(day, 13, 0)));

        choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong()).andExpect(status().isOk());
        account.busy(at(day, 9, 30), at(day, 10, 0));
        schedulingService.scheduleChosenSlots();

        meeting = json(mockMvc.perform(get(candidateMeeting(scenario)).with(candidate(scenario.candidate())))
                .andExpect(jsonPath("$.status").value("AWAITING_CANDIDATE"))
                .andExpect(jsonPath("$.slots[0].available").value(false))
                .andExpect(jsonPath("$.slots[1].available").value(true)));
        awaitNotification(scenario.candidate(), "MEETING_SLOT_TAKEN");
        choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong()).andExpect(status().isConflict());

        choose(scenario, meeting.at("/slots/1/id").asText(), meeting.path("version").asLong()).andExpect(status().isOk());
        account.busy(at(day, 13, 0), at(day, 14, 0));
        schedulingService.scheduleChosenSlots();

        meeting = json(mockMvc.perform(get(recruiterMeeting(scenario)).with(recruiter(scenario.recruiter())))
                .andExpect(jsonPath("$.status").value("NEEDS_NEW_SLOTS")));
        awaitNotification(scenario.recruiter(), "MEETING_NEEDS_NEW_SLOTS");
        replace(scenario, 45, meeting.path("version").asLong(), at(day.plusDays(1), 9, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AWAITING_CANDIDATE"))
                .andExpect(jsonPath("$.slots.length()").value(1));
        assertThat(account.invitations()).isEmpty();
    }

    @Test
    void doesNotTreatOwnMeetingCreatedBeforeCrashAsTakenDate() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount account = calendar.connect(scenario.recruiter());
        JsonNode meeting = json(propose(scenario, 30, at(day, 15, 0)));
        String slotId = meeting.at("/slots/0/id").asText();
        choose(scenario, slotId, meeting.path("version").asLong()).andExpect(status().isOk());
        account.ownMeeting(at(day, 15, 0), at(day, 15, 30), UUID.fromString(slotId));

        schedulingService.scheduleChosenSlots();

        mockMvc.perform(get(candidateMeeting(scenario)).with(candidate(scenario.candidate())))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.addedToCalendar").value(true));
    }

    @Test
    void retriesCalendarFailuresAndAsksForNewDatesAfterMaximumAttempts() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount account = calendar.connect(scenario.recruiter()).failWith(new CalendarUnavailableException("Graph is down"));
        JsonNode meeting = json(propose(scenario, 30, at(day, 16, 0)));
        choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong()).andExpect(status().isOk());

        for (int attempt = 1; attempt < MAX_SCHEDULING_ATTEMPTS; attempt++) {
            schedulingService.scheduleChosenSlots();
        }
        assertThat(statusOf(scenario)).isEqualTo("SCHEDULING");
        assertThat(attemptsOf(scenario)).isEqualTo(MAX_SCHEDULING_ATTEMPTS - 1);

        schedulingService.scheduleChosenSlots();

        assertThat(statusOf(scenario)).isEqualTo("NEEDS_NEW_SLOTS");
        awaitNotification(scenario.recruiter(), "MEETING_NEEDS_NEW_SLOTS");
        account.failWith(null);
        schedulingService.scheduleChosenSlots();
        assertThat(account.invitations()).isEmpty();
    }

    @Test
    void schedulesInAppWhenCalendarAccessWasRevokedAfterChoice() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount account = calendar.connect(scenario.recruiter());
        JsonNode meeting = json(propose(scenario, 30, at(day, 12, 0)));
        choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong()).andExpect(status().isOk());
        account.failWith(new CalendarReconnectRequiredException("consent revoked"));

        schedulingService.scheduleChosenSlots();

        mockMvc.perform(get(recruiterMeeting(scenario)).with(recruiter(scenario.recruiter())))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.addedToCalendar").value(false));
    }

    @Test
    void rejectsInvalidProposalsAndOutdatedOrRepeatedAnswers() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        Instant now = Instant.now();

        propose(scenario, 20, at(day, 9, 0)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("durationMinutes"));
        propose(scenario, 30, now.minus(Duration.ofHours(1))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("slotStarts"));
        propose(scenario, 30, now.plus(Duration.ofDays(61))).andExpect(status().isBadRequest());
        propose(scenario, 60, at(day, 9, 0), at(day, 9, 30)).andExpect(status().isBadRequest());
        propose(scenario, 30, at(day, 9, 0), at(day, 9, 0)).andExpect(status().isBadRequest());
        propose(scenario, 30, at(day, 9, 0), at(day, 10, 0), at(day, 11, 0), at(day, 12, 0), at(day, 13, 0), at(day, 14, 0))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(recruiterMeeting(scenario) + "/free-slots").param("durationMinutes", "50").with(recruiter(scenario.recruiter())))
                .andExpect(status().isBadRequest());

        JsonNode meeting = json(propose(scenario, 30, at(day, 9, 0), at(day, 10, 0)).andExpect(status().isCreated()));
        propose(scenario, 30, at(day, 11, 0)).andExpect(status().isConflict());
        replace(scenario, 30, meeting.path("version").asLong() + 1, at(day, 11, 0)).andExpect(status().isConflict());
        choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong() + 1).andExpect(status().isConflict());
        choose(scenario, UUID.randomUUID().toString(), meeting.path("version").asLong()).andExpect(status().isConflict());

        JsonNode scheduled = json(choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong())
                .andExpect(status().isOk()));
        choose(scenario, meeting.at("/slots/1/id").asText(), scheduled.path("version").asLong()).andExpect(status().isConflict());
    }

    @Test
    void hidesMeetingsOfOtherUsersAndOfUnconfirmedMatches() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        propose(scenario, 30, at(day, 9, 0)).andExpect(status().isCreated());
        UUID otherRecruiter = data.recruiter();
        UUID otherCandidate = data.candidate();

        mockMvc.perform(get(recruiterMeeting(scenario)).with(recruiter(otherRecruiter))).andExpect(status().isNotFound());
        mockMvc.perform(post(recruiterMeeting(scenario)).with(recruiter(otherRecruiter)).contentType(MediaType.APPLICATION_JSON)
                .content(proposalJson(30, List.of(at(day, 10, 0)), null))).andExpect(status().isNotFound());
        mockMvc.perform(get(candidateMeeting(scenario)).with(candidate(otherCandidate))).andExpect(status().isNotFound());
        mockMvc.perform(get(candidateMeeting(scenario)).with(recruiter(scenario.recruiter()))).andExpect(status().isForbidden());
        mockMvc.perform(get(recruiterMeeting(scenario)).with(candidate(scenario.candidate()))).andExpect(status().isForbidden());

        Scenario onlyInterested = matchedScenario();
        answer(candidate(onlyInterested.candidate()), "/api/candidate/matches/" + onlyInterested.matchId() + "/interest", 0)
                .andExpect(status().isOk());
        propose(onlyInterested, 30, at(day, 9, 0)).andExpect(status().isNotFound());
    }

    @Test
    void letsOnlyOneOfConcurrentChoicesWin() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        calendar.connect(scenario.recruiter());
        JsonNode meeting = json(propose(scenario, 30, at(day, 9, 0), at(day, 10, 0)));
        long version = meeting.path("version").asLong();
        List<UUID> slotIds = List.of(UUID.fromString(meeting.at("/slots/0/id").asText()), UUID.fromString(meeting.at("/slots/1/id").asText()));
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> choices = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            for (UUID slotId : slotIds) {
                choices.add(executor.submit(() -> {
                    start.await();
                    try {
                        candidateMeetingService.choose(scenario.candidate(), scenario.matchId(), slotId, version);
                        return true;
                    } catch (ObjectOptimisticLockingFailureException | MeetingStateConflictException lost) {
                        return false;
                    }
                }));
            }
            start.countDown();
        }

        int successful = 0;
        for (Future<Boolean> choice : choices) {
            successful += choice.get() ? 1 : 0;
        }
        assertThat(successful).isEqualTo(1);
        assertThat(statusOf(scenario)).isEqualTo("SCHEDULING");
        assertThat(jdbcTemplate.queryForObject("SELECT chosen_slot_id FROM meeting_proposal WHERE match_id = ?", UUID.class, scenario.matchId()))
                .isIn(slotIds);
    }

    @Test
    void leavesClaimedDateToItsWorkerUntilTheClaimExpires() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount account = calendar.connect(scenario.recruiter());
        JsonNode meeting = json(propose(scenario, 30, at(day, 8, 0)));
        choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong()).andExpect(status().isOk());
        UUID proposalId = UUID.fromString(meeting.path("id").asText());
        Instant now = Instant.now();
        List<UUID> claimedByFirstWorker = transactionTemplate.execute(transaction ->
                schedulingRepository.claimChosenSlots(500, now, now.plus(Duration.ofMinutes(2))));
        assertThat(claimedByFirstWorker).contains(proposalId);

        schedulingService.scheduleChosenSlots();

        assertThat(statusOf(scenario)).isEqualTo("SCHEDULING");
        assertThat(account.invitations()).isEmpty();
        Instant afterClaimExpired = now.plus(Duration.ofMinutes(3));
        List<UUID> claimedAfterExpiry = transactionTemplate.execute(transaction ->
                schedulingRepository.claimChosenSlots(500, afterClaimExpired, afterClaimExpired.plus(Duration.ofMinutes(2))));
        assertThat(claimedAfterExpiry).contains(proposalId);
    }

    @Test
    void reportsCalendarAsNotConfiguredWithoutMicrosoftCredentials() throws Exception {
        UUID recruiter = data.recruiter();

        mockMvc.perform(get("/api/recruiter/calendar").with(recruiter(recruiter)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NOT_CONFIGURED"));
        mockMvc.perform(post("/api/recruiter/calendar/authorization").with(recruiter(recruiter)))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void recruiterCancelsScheduledMeetingRemovesItFromCalendarAndCanProposeAgain() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount account = calendar.connect(scenario.recruiter());
        JsonNode scheduled = scheduledMeeting(scenario, day, 10);
        String eventId = "event-" + scheduled.at("/chosenSlot/id").asText();

        cancelAsRecruiter(scenario, " Stanowisko zostało obsadzone ", scheduled.path("version").asLong() + 1).andExpect(status().isConflict());
        JsonNode cancelled = json(cancelAsRecruiter(scenario, " Stanowisko zostało obsadzone ", scheduled.path("version").asLong())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledBy").value("RECRUITER"))
                .andExpect(jsonPath("$.cancellationReason").value("Stanowisko zostało obsadzone"))
                .andExpect(jsonPath("$.cancelledAt").isNotEmpty())
                .andExpect(jsonPath("$.addedToCalendar").value(false))
                .andExpect(jsonPath("$.joinUrl").isEmpty())
                .andExpect(jsonPath("$.chosenSlot.id").value(scheduled.at("/chosenSlot/id").asText())));
        awaitNotification(scenario.candidate(), "MEETING_CANCELLED_BY_RECRUITER");
        assertThat(account.cancellations()).isEmpty();

        calendarCancellationService.cancelCalendarEvents();
        calendarCancellationService.cancelCalendarEvents();

        assertThat(account.cancellations()).containsExactly(new ScriptedCancellation(eventId,
                "Rozmowa została odwołana przez rekrutera. Powód: Stanowisko zostało obsadzone"));
        assertThat(cancellationStatusesOf(scenario)).containsExactly("DONE");
        cancelAsCandidate(scenario, null, cancelled.path("version").asLong()).andExpect(status().isConflict());
        choose(scenario, cancelled.at("/slots/0/id").asText(), cancelled.path("version").asLong()).andExpect(status().isConflict());

        replace(scenario, 30, cancelled.path("version").asLong(), at(day.plusDays(1), 9, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AWAITING_CANDIDATE"))
                .andExpect(jsonPath("$.cancelledBy").isEmpty())
                .andExpect(jsonPath("$.cancellationReason").isEmpty())
                .andExpect(jsonPath("$.chosenSlot").isEmpty())
                .andExpect(jsonPath("$.slots.length()").value(1));
    }

    @Test
    void recruiterMovesScheduledMeetingAndCandidateCanPickTheSameTimeAgain() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount account = calendar.connect(scenario.recruiter());
        JsonNode scheduled = scheduledMeeting(scenario, day, 11);
        String previousSlotId = scheduled.at("/chosenSlot/id").asText();

        JsonNode moved = json(replace(scenario, 45, scheduled.path("version").asLong(), at(day, 11, 0), at(day, 14, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AWAITING_CANDIDATE"))
                .andExpect(jsonPath("$.durationMinutes").value(45))
                .andExpect(jsonPath("$.addedToCalendar").value(false)));
        awaitNotification(scenario.candidate(), "MEETING_RESCHEDULED");
        assertThat(moved.at("/slots/0/id").asText()).isNotEqualTo(previousSlotId);

        choose(scenario, moved.at("/slots/0/id").asText(), moved.path("version").asLong()).andExpect(status().isOk());
        schedulingService.scheduleChosenSlots();
        calendarCancellationService.cancelCalendarEvents();

        assertThat(statusOf(scenario)).isEqualTo("SCHEDULED");
        assertThat(account.invitations()).extracting(MeetingInvitation::meetingKey)
                .containsExactly(UUID.fromString(previousSlotId), UUID.fromString(moved.at("/slots/0/id").asText()));
        assertThat(account.cancellations()).extracting(ScriptedCancellation::calendarEventId).containsExactly("event-" + previousSlotId);
        assertThat(account.cancellations().getFirst().comment())
                .isEqualTo("Termin rozmowy został zmieniony. Wybierz nowy termin w Candidate Manager.");
    }

    @Test
    void candidateAsksForAnotherDateAndRecruiterProposesNewOnes() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        JsonNode meeting = json(propose(scenario, 30, at(day, 9, 0)));
        JsonNode scheduled = json(choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong())
                .andExpect(jsonPath("$.status").value("SCHEDULED")));

        JsonNode requested = json(mockMvc.perform(post(candidateMeeting(scenario) + "/reschedule-request").with(candidate(scenario.candidate()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"Jestem wtedy w podróży\", \"version\": %d}".formatted(scheduled.path("version").asLong())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEEDS_NEW_SLOTS"))
                .andExpect(jsonPath("$.rescheduleRequested").value(true))
                .andExpect(jsonPath("$.rescheduleReason").value("Jestem wtedy w podróży"))
                .andExpect(jsonPath("$.chosenSlot").isEmpty())
                .andExpect(jsonPath("$.slots[0].available").value(false)));
        awaitNotification(scenario.recruiter(), "MEETING_RESCHEDULE_REQUESTED");
        assertThat(cancellationStatusesOf(scenario)).isEmpty();

        replace(scenario, 30, requested.path("version").asLong(), at(day, 9, 0), at(day, 13, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AWAITING_CANDIDATE"))
                .andExpect(jsonPath("$.rescheduleRequested").value(false))
                .andExpect(jsonPath("$.rescheduleReason").isEmpty())
                .andExpect(jsonPath("$.slots[0].available").value(true));
        data.relayAndAwait(() -> notificationCount(scenario.candidate(), "MEETING_PROPOSED") == 2);
    }

    @Test
    void candidateCancelsScheduledMeetingAndRecruiterIsTold() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        JsonNode meeting = json(propose(scenario, 30, at(day, 15, 0)));
        JsonNode scheduled = json(choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong()));

        cancelAsCandidate(scenario, "   ", scheduled.path("version").asLong())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledBy").value("CANDIDATE"))
                .andExpect(jsonPath("$.cancellationReason").isEmpty());

        awaitNotification(scenario.recruiter(), "MEETING_CANCELLED_BY_CANDIDATE");
        assertThat(cancellationStatusesOf(scenario)).isEmpty();
    }

    @Test
    void rejectsCancellingMeetingsThatAreNotScheduledOrAlreadyStartedOrOfOtherUsers() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount account = calendar.connect(scenario.recruiter());
        JsonNode meeting = json(propose(scenario, 30, at(day, 12, 0)));
        long version = meeting.path("version").asLong();

        cancelAsRecruiter(scenario, null, version).andExpect(status().isConflict());
        cancelAsCandidate(scenario, null, version).andExpect(status().isConflict());
        JsonNode scheduling = json(choose(scenario, meeting.at("/slots/0/id").asText(), version)
                .andExpect(jsonPath("$.status").value("SCHEDULING")));
        cancelAsCandidate(scenario, null, scheduling.path("version").asLong()).andExpect(status().isConflict());
        replace(scenario, 30, scheduling.path("version").asLong(), at(day, 13, 0)).andExpect(status().isConflict());
        schedulingService.scheduleChosenSlots();
        long scheduledVersion = json(mockMvc.perform(get(candidateMeeting(scenario)).with(candidate(scenario.candidate()))))
                .path("version").asLong();

        cancelAsRecruiter(scenario, "x".repeat(501), scheduledVersion).andExpect(status().isBadRequest());
        mockMvc.perform(post(recruiterMeeting(scenario) + "/cancellation").with(recruiter(data.recruiter()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\": %d}".formatted(scheduledVersion)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(candidateMeeting(scenario) + "/cancellation").with(candidate(data.candidate()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\": %d}".formatted(scheduledVersion)))
                .andExpect(status().isNotFound());
        jdbcTemplate.update("""
                UPDATE meeting_slot SET starts_at = now() - INTERVAL '5 minutes', ends_at = now() + INTERVAL '25 minutes'
                WHERE id = (SELECT chosen_slot_id FROM meeting_proposal WHERE match_id = ?)
                """, scenario.matchId());

        cancelAsRecruiter(scenario, null, scheduledVersion).andExpect(status().isConflict());
        cancelAsCandidate(scenario, null, scheduledVersion).andExpect(status().isConflict());
        replace(scenario, 30, scheduledVersion, at(day, 13, 0)).andExpect(status().isConflict());
        assertThat(statusOf(scenario)).isEqualTo("SCHEDULED");
        assertThat(account.cancellations()).isEmpty();
    }

    @Test
    void leavesEventInCalendarWhenItIsDisconnectedAndGivesUpAfterMaximumAttempts() throws Exception {
        Scenario disconnected = confirmedScenario();
        Scenario failing = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount disconnectedAccount = calendar.connect(disconnected.recruiter());
        ScriptedAccount failingAccount = calendar.connect(failing.recruiter());
        JsonNode disconnectedMeeting = scheduledMeeting(disconnected, day, 9);
        JsonNode failingMeeting = scheduledMeeting(failing, day, 9);
        cancelAsRecruiter(disconnected, null, disconnectedMeeting.path("version").asLong()).andExpect(status().isOk());
        cancelAsRecruiter(failing, null, failingMeeting.path("version").asLong()).andExpect(status().isOk());
        disconnectedAccount.status(CalendarStatus.NOT_CONNECTED);
        failingAccount.failWith(new CalendarUnavailableException("Graph is down"));

        for (int attempt = 1; attempt < MAX_SCHEDULING_ATTEMPTS; attempt++) {
            calendarCancellationService.cancelCalendarEvents();
        }
        assertThat(cancellationStatusesOf(disconnected)).containsExactly("ABANDONED");
        assertThat(cancellationStatusesOf(failing)).containsExactly("PENDING");

        calendarCancellationService.cancelCalendarEvents();
        failingAccount.failWith(null);
        calendarCancellationService.cancelCalendarEvents();

        assertThat(cancellationStatusesOf(failing)).containsExactly("ABANDONED");
        assertThat(failingAccount.cancellations()).isEmpty();
        assertThat(disconnectedAccount.cancellations()).isEmpty();
    }

    @Test
    void leavesClaimedCalendarCancellationToItsWorkerUntilTheClaimExpires() throws Exception {
        Scenario scenario = confirmedScenario();
        LocalDate day = nextWorkingDay();
        ScriptedAccount account = calendar.connect(scenario.recruiter());
        JsonNode scheduled = scheduledMeeting(scenario, day, 16);
        cancelAsRecruiter(scenario, null, scheduled.path("version").asLong()).andExpect(status().isOk());
        UUID cancellationId = jdbcTemplate.queryForObject("""
                SELECT cancellation.id FROM meeting_calendar_cancellation cancellation
                JOIN meeting_proposal proposal ON proposal.id = cancellation.proposal_id WHERE proposal.match_id = ?
                """, UUID.class, scenario.matchId());
        Instant now = Instant.now();
        assertThat(claimCancellations(now)).contains(cancellationId);

        calendarCancellationService.cancelCalendarEvents();

        assertThat(account.cancellations()).isEmpty();
        assertThat(cancellationStatusesOf(scenario)).containsExactly("PENDING");
        assertThat(claimCancellations(now.plus(Duration.ofMinutes(3)))).contains(cancellationId);
    }

    private List<UUID> claimCancellations(Instant now) {
        return transactionTemplate.execute(transaction -> cancellationRepository.claimPending(500, now, now.plus(Duration.ofMinutes(2))))
                .stream().map(MeetingCalendarCancellationRepository.CalendarEventCancellation::id).toList();
    }

    private JsonNode scheduledMeeting(Scenario scenario, LocalDate day, int hour) throws Exception {
        JsonNode meeting = json(propose(scenario, 30, at(day, hour, 0)));
        choose(scenario, meeting.at("/slots/0/id").asText(), meeting.path("version").asLong()).andExpect(status().isOk());
        schedulingService.scheduleChosenSlots();
        return json(mockMvc.perform(get(recruiterMeeting(scenario)).with(recruiter(scenario.recruiter())))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.addedToCalendar").value(true)));
    }

    private ResultActions cancelAsRecruiter(Scenario scenario, String reason, long version) throws Exception {
        return mockMvc.perform(post(recruiterMeeting(scenario) + "/cancellation").with(recruiter(scenario.recruiter()))
                .contentType(MediaType.APPLICATION_JSON).content(reasonJson(reason, version)));
    }

    private ResultActions cancelAsCandidate(Scenario scenario, String reason, long version) throws Exception {
        return mockMvc.perform(post(candidateMeeting(scenario) + "/cancellation").with(candidate(scenario.candidate()))
                .contentType(MediaType.APPLICATION_JSON).content(reasonJson(reason, version)));
    }

    private String reasonJson(String reason, long version) throws Exception {
        return "{\"reason\": %s, \"version\": %d}".formatted(objectMapper.writeValueAsString(reason), version);
    }

    private int notificationCount(UUID userId, String type) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM notification WHERE recipient_user_id = ? AND type = ?",
                Integer.class, userId, type);
    }

    private List<String> cancellationStatusesOf(Scenario scenario) {
        return jdbcTemplate.queryForList("""
                SELECT cancellation.status FROM meeting_calendar_cancellation cancellation
                JOIN meeting_proposal proposal ON proposal.id = cancellation.proposal_id
                WHERE proposal.match_id = ?
                """, String.class, scenario.matchId());
    }

    private Scenario confirmedScenario() throws Exception {
        Scenario scenario = matchedScenario();
        answer(candidate(scenario.candidate()), "/api/candidate/matches/" + scenario.matchId() + "/interest", 0).andExpect(status().isOk());
        answer(recruiter(scenario.recruiter()), "/api/recruiter/matches/" + scenario.matchId() + "/confirm", 1).andExpect(status().isOk());
        return scenario;
    }

    private Scenario matchedScenario() {
        List<String> skills = data.uniqueSkills(2);
        UUID candidate = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, skills));
        UUID recruiter = data.recruiter();
        UUID request = data.publishedRequest(recruiter, RequestSpec.remote(skills));
        UUID matchId = jdbcTemplate.queryForObject("""
                SELECT candidate_match.id FROM candidate_match JOIN candidate ON candidate.id = candidate_match.candidate_id
                WHERE candidate_match.hiring_request_id = ? AND candidate.user_id = ?
                """, UUID.class, request, candidate);
        return new Scenario(candidate, recruiter, matchId);
    }

    private ResultActions propose(Scenario scenario, int durationMinutes, Instant... starts) throws Exception {
        return mockMvc.perform(post(recruiterMeeting(scenario)).with(recruiter(scenario.recruiter()))
                .contentType(MediaType.APPLICATION_JSON).content(proposalJson(durationMinutes, List.of(starts), null)));
    }

    private ResultActions replace(Scenario scenario, int durationMinutes, long version, Instant... starts) throws Exception {
        return mockMvc.perform(put(recruiterMeeting(scenario)).with(recruiter(scenario.recruiter()))
                .contentType(MediaType.APPLICATION_JSON).content(proposalJson(durationMinutes, List.of(starts), version)));
    }

    private ResultActions choose(Scenario scenario, String slotId, long version) throws Exception {
        return mockMvc.perform(post(candidateMeeting(scenario) + "/choice").with(candidate(scenario.candidate()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"slotId\": \"%s\", \"version\": %d}".formatted(slotId, version)));
    }

    private ResultActions answer(RequestPostProcessor user, String path, long version) throws Exception {
        return mockMvc.perform(post(path).with(user).contentType(MediaType.APPLICATION_JSON).content("{\"version\": " + version + "}"));
    }

    private static String proposalJson(int durationMinutes, List<Instant> starts, Long version) {
        String slotStarts = starts.stream().map(start -> "\"" + start + "\"").collect(Collectors.joining(", "));
        String versionField = version == null ? "" : ", \"version\": " + version;
        return "{\"durationMinutes\": %d, \"slotStarts\": [%s]%s}".formatted(durationMinutes, slotStarts, versionField);
    }

    private String statusOf(Scenario scenario) {
        return jdbcTemplate.queryForObject("SELECT status FROM meeting_proposal WHERE match_id = ?", String.class, scenario.matchId());
    }

    private int attemptsOf(Scenario scenario) {
        return jdbcTemplate.queryForObject("SELECT scheduling_attempts FROM meeting_proposal WHERE match_id = ?", Integer.class, scenario.matchId());
    }

    private void awaitNotification(UUID userId, String type) {
        data.relayAndAwait(() -> jdbcTemplate.queryForList("SELECT type FROM notification WHERE recipient_user_id = ?",
                String.class, userId).contains(type));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static List<Instant> startsOf(JsonNode slots) {
        List<Instant> starts = new ArrayList<>();
        slots.forEach(slot -> starts.add(Instant.parse(slot.path("startsAt").asText())));
        return starts;
    }

    private static LocalDate nextWorkingDay() {
        LocalDate day = LocalDate.now(WARSAW).plusDays(1);
        while (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY) {
            day = day.plusDays(1);
        }
        return day;
    }

    private static Instant at(LocalDate day, int hour, int minute) {
        return day.atTime(hour, minute).atZone(WARSAW).toInstant();
    }

    private static String recruiterMeeting(Scenario scenario) {
        return "/api/recruiter/matches/" + scenario.matchId() + "/meeting";
    }

    private static String candidateMeeting(Scenario scenario) {
        return "/api/candidate/matches/" + scenario.matchId() + "/meeting";
    }

    private static RequestPostProcessor candidate(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString())).authorities(new SimpleGrantedAuthority("ROLE_CANDIDATE"));
    }

    private static RequestPostProcessor recruiter(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString())).authorities(new SimpleGrantedAuthority("ROLE_RECRUITER"));
    }

    private record Scenario(UUID candidate, UUID recruiter, UUID matchId) {
    }
}
