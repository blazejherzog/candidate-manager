package com.candidate_manager.matching;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.matching.MatchingTestData.ProfileSpec;
import com.candidate_manager.matching.MatchingTestData.RequestSpec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.UUID;

import static com.candidate_manager.matching.MatchingTestData.KRAKOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MatchLifecycleIntegrationTest {

    @Autowired
    private MatchingTestData data;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void notifiesCandidateAndShowsCompanyAndSkillsWithoutRecruiterContact() throws Exception {
        Scenario scenario = matchedScenario();
        awaitNotification(scenario.candidate(), "MATCH_PROPOSED");

        mockMvc.perform(get("/api/candidate/matches").with(candidate(scenario.candidate())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].state").value("PROPOSED"))
                .andExpect(jsonPath("$[0].companyName").value("Acme"))
                .andExpect(jsonPath("$[0].positionName").value("Stanowisko"));
        mockMvc.perform(get("/api/candidate/matches/" + scenario.matchId()).with(candidate(scenario.candidate())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.company.name").value("Acme"))
                .andExpect(jsonPath("$.skills[?(@.shared == true)]", hasSize(2)))
                .andExpect(jsonPath("$.skills[?(@.shared == false)]", hasSize(1)))
                .andExpect(jsonPath("$.workMode").value("REMOTE"))
                .andExpect(jsonPath("$.recruiter").doesNotExist());
        mockMvc.perform(get("/api/notifications").with(candidate(scenario.candidate())))
                .andExpect(jsonPath("$.items[0].type").value("MATCH_PROPOSED"))
                .andExpect(jsonPath("$.items[0].matchId").value(scenario.matchId().toString()))
                .andExpect(jsonPath("$.items[0].companyName").value("Acme"))
                .andExpect(jsonPath("$.items[0].read").value(false));
    }

    @Test
    void keepsCandidateAnonymousForRecruiterUntilCandidateIsInterested() throws Exception {
        Scenario scenario = matchedScenario();
        String candidateEmail = scenario.candidate() + "@example.com";

        mockMvc.perform(get("/api/hiring-requests/" + scenario.requestId() + "/matches").with(recruiter(scenario.recruiter())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].state").value("PROPOSED"))
                .andExpect(jsonPath("$[0].candidateName").doesNotExist())
                .andExpect(content().string(not(containsString("Kowalski"))));
        mockMvc.perform(get("/api/recruiter/matches/" + scenario.matchId()).with(recruiter(scenario.recruiter())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidate").doesNotExist())
                .andExpect(content().string(not(containsString(candidateEmail))));
        mockMvc.perform(post("/api/recruiter/matches/" + scenario.matchId() + "/confirm").with(recruiter(scenario.recruiter()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\": 0}"))
                .andExpect(status().isConflict());
    }

    @Test
    void revealsBothSidesStepByStepAndNotifiesEachOfThem() throws Exception {
        Scenario scenario = matchedScenario();

        answerAsCandidate(scenario, "interest", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CANDIDATE_INTERESTED"))
                .andExpect(jsonPath("$.recruiter").doesNotExist());
        awaitNotification(scenario.recruiter(), "CANDIDATE_INTERESTED");
        mockMvc.perform(get("/api/hiring-requests/" + scenario.requestId() + "/matches").with(recruiter(scenario.recruiter())))
                .andExpect(jsonPath("$[0].candidateName").value("Jan Kowalski"));
        mockMvc.perform(get("/api/recruiter/matches/" + scenario.matchId()).with(recruiter(scenario.recruiter())))
                .andExpect(jsonPath("$.candidate.email").value(scenario.candidate() + "@example.com"))
                .andExpect(jsonPath("$.candidate.city.name").value("Kraków"))
                .andExpect(jsonPath("$.candidate.skills[?(@.shared == true)]", hasSize(2)));

        answerAsRecruiter(scenario, "confirm", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("RECRUITER_CONFIRMED"));
        awaitNotification(scenario.candidate(), "RECRUITER_CONFIRMED");
        mockMvc.perform(get("/api/candidate/matches/" + scenario.matchId()).with(candidate(scenario.candidate())))
                .andExpect(jsonPath("$.state").value("RECRUITER_CONFIRMED"))
                .andExpect(jsonPath("$.recruiter.firstName").value("Ewa"))
                .andExpect(jsonPath("$.recruiter.email").value(scenario.recruiter() + "@example.com"));
    }

    @Test
    void endsProcessWhenEitherSideDeclines() throws Exception {
        Scenario declinedByCandidate = matchedScenario();
        answerAsCandidate(declinedByCandidate, "decline", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CANDIDATE_DECLINED"));
        answerAsCandidate(declinedByCandidate, "interest", 1).andExpect(status().isConflict());
        answerAsRecruiter(declinedByCandidate, "confirm", 1).andExpect(status().isConflict());
        mockMvc.perform(get("/api/hiring-requests/" + declinedByCandidate.requestId() + "/matches").with(recruiter(declinedByCandidate.recruiter())))
                .andExpect(jsonPath("$[0].state").value("CANDIDATE_DECLINED"))
                .andExpect(jsonPath("$[0].candidateName").doesNotExist());

        Scenario declinedByRecruiter = matchedScenario();
        answerAsCandidate(declinedByRecruiter, "interest", 0).andExpect(status().isOk());
        answerAsRecruiter(declinedByRecruiter, "decline", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("RECRUITER_DECLINED"));
        awaitNotification(declinedByRecruiter.candidate(), "RECRUITER_DECLINED");
        mockMvc.perform(get("/api/candidate/matches/" + declinedByRecruiter.matchId()).with(candidate(declinedByRecruiter.candidate())))
                .andExpect(jsonPath("$.recruiter").doesNotExist());
        assertThat(jdbcTemplate.queryForList("SELECT type FROM notification WHERE recipient_user_id = ? AND match_id = ?",
                String.class, declinedByCandidate.recruiter(), declinedByCandidate.matchId())).isEmpty();
    }

    @Test
    void rejectsAnswersBasedOnOutdatedVersion() throws Exception {
        Scenario scenario = matchedScenario();

        answerAsCandidate(scenario, "interest", 7).andExpect(status().isConflict());
        answerAsCandidate(scenario, "interest", 0).andExpect(status().isOk());
        answerAsCandidate(scenario, "decline", 0).andExpect(status().isConflict());
    }

    @Test
    void expiresUnansweredProposalsOfClosedRequestButLetsRecruiterConfirmInterestedCandidates() throws Exception {
        List<String> skills = data.uniqueSkills(1);
        UUID recruiter = data.recruiter();
        UUID waiting = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, skills));
        UUID interested = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, skills));
        UUID request = data.publishedRequest(recruiter, RequestSpec.remote(skills));
        UUID interestedMatch = matchOf(request, interested);
        UUID waitingMatch = matchOf(request, waiting);
        answer(candidate(interested), "/api/candidate/matches/" + interestedMatch + "/interest", 0).andExpect(status().isOk());

        data.close(recruiter, request);

        mockMvc.perform(get("/api/candidate/matches/" + waitingMatch).with(candidate(waiting)))
                .andExpect(jsonPath("$.state").value("EXPIRED"));
        answer(candidate(waiting), "/api/candidate/matches/" + waitingMatch + "/interest", 0).andExpect(status().isConflict());
        answer(recruiter(recruiter), "/api/recruiter/matches/" + interestedMatch + "/confirm", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("RECRUITER_CONFIRMED"));
    }

    @Test
    void hidesMatchesOfOtherUsers() throws Exception {
        Scenario scenario = matchedScenario();
        UUID otherCandidate = data.candidate();
        UUID otherRecruiter = data.recruiter();

        mockMvc.perform(get("/api/candidate/matches/" + scenario.matchId()).with(candidate(otherCandidate))).andExpect(status().isNotFound());
        answer(candidate(otherCandidate), "/api/candidate/matches/" + scenario.matchId() + "/interest", 0).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/candidate/matches").with(candidate(otherCandidate))).andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get("/api/recruiter/matches/" + scenario.matchId()).with(recruiter(otherRecruiter))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/hiring-requests/" + scenario.requestId() + "/matches").with(recruiter(otherRecruiter))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/candidate/matches").with(recruiter(scenario.recruiter()))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/recruiter/matches/" + scenario.matchId()).with(candidate(scenario.candidate()))).andExpect(status().isForbidden());
    }

    @Test
    void countsMarksAndHidesNotificationsPerUser() throws Exception {
        Scenario first = matchedScenario();
        awaitNotification(first.candidate(), "MATCH_PROPOSED");
        List<String> skills = data.uniqueSkills(1);
        data.update(first.candidate(), ProfileSpec.remoteIn(KRAKOW, skills));
        data.publishedRequest(first.recruiter(), RequestSpec.remote(skills));
        data.relayAndAwait(() -> notificationTypes(first.candidate()).size() == 2);

        mockMvc.perform(get("/api/notifications/unread-count").with(candidate(first.candidate())))
                .andExpect(jsonPath("$.unread").value(2));
        JsonNode notifications = json(mockMvc.perform(get("/api/notifications").with(candidate(first.candidate())))
                .andExpect(jsonPath("$.items", hasSize(2))));
        String newest = notifications.at("/items/0/id").asText();

        mockMvc.perform(post("/api/notifications/" + newest + "/read").with(recruiter(first.recruiter()))).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/notifications/" + newest + "/read").with(candidate(first.candidate())))
                .andExpect(jsonPath("$.read").value(true));
        mockMvc.perform(get("/api/notifications/unread-count").with(candidate(first.candidate()))).andExpect(jsonPath("$.unread").value(1));
        mockMvc.perform(post("/api/notifications/read-all").with(candidate(first.candidate()))).andExpect(jsonPath("$.unread").value(0));
        mockMvc.perform(get("/api/notifications").with(candidate(first.candidate())))
                .andExpect(jsonPath("$.items[*].read", contains(true, true)));
        mockMvc.perform(get("/api/notifications").param("size", "51").with(candidate(first.candidate()))).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/notifications/unread-count")).andExpect(status().isUnauthorized());
    }

    private Scenario matchedScenario() {
        List<String> skills = data.uniqueSkills(3);
        UUID candidate = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(skills.get(0), skills.get(1))));
        UUID recruiter = data.recruiter();
        UUID request = data.publishedRequest(recruiter, RequestSpec.remote(skills));
        return new Scenario(candidate, recruiter, request, matchOf(request, candidate));
    }

    private UUID matchOf(UUID requestId, UUID candidateUserId) {
        return jdbcTemplate.queryForObject("""
                SELECT candidate_match.id FROM candidate_match JOIN candidate ON candidate.id = candidate_match.candidate_id
                WHERE candidate_match.hiring_request_id = ? AND candidate.user_id = ?
                """, UUID.class, requestId, candidateUserId);
    }

    private ResultActions answerAsCandidate(Scenario scenario, String answer, long version) throws Exception {
        return answer(candidate(scenario.candidate()), "/api/candidate/matches/" + scenario.matchId() + "/" + answer, version);
    }

    private ResultActions answerAsRecruiter(Scenario scenario, String answer, long version) throws Exception {
        return answer(recruiter(scenario.recruiter()), "/api/recruiter/matches/" + scenario.matchId() + "/" + answer, version);
    }

    private ResultActions answer(RequestPostProcessor user, String path, long version) throws Exception {
        return mockMvc.perform(post(path).with(user).contentType(MediaType.APPLICATION_JSON).content("{\"version\": " + version + "}"));
    }

    private void awaitNotification(UUID userId, String type) {
        data.relayAndAwait(() -> notificationTypes(userId).contains(type));
    }

    private List<String> notificationTypes(UUID userId) {
        return jdbcTemplate.queryForList("SELECT type FROM notification WHERE recipient_user_id = ?", String.class, userId);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static RequestPostProcessor candidate(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString())).authorities(new SimpleGrantedAuthority("ROLE_CANDIDATE"));
    }

    private static RequestPostProcessor recruiter(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString())).authorities(new SimpleGrantedAuthority("ROLE_RECRUITER"));
    }

    private record Scenario(UUID candidate, UUID recruiter, UUID requestId, UUID matchId) {
    }
}
