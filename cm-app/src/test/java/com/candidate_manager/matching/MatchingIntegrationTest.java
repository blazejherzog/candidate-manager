package com.candidate_manager.matching;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.matching.MatchingTestData.ProfileSpec;
import com.candidate_manager.matching.MatchingTestData.RequestSpec;
import com.candidate_manager.shared.event.CandidateProfileChangedEvent;
import com.candidate_manager.shared.event.HiringRequestPublishedEvent;
import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.candidate_manager.matching.MatchingTestData.BOCHNIA;
import static com.candidate_manager.matching.MatchingTestData.GDANSK;
import static com.candidate_manager.matching.MatchingTestData.KRAKOW;
import static com.candidate_manager.matching.MatchingTestData.WIELICZKA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MatchingIntegrationTest {

    @Autowired
    private MatchingTestData data;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void matchesCandidatesWithAtLeastSixtyPercentOfRequestedSkills() {
        List<String> skills = data.uniqueSkills(5);
        UUID threeOfFive = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(skills.get(0), skills.get(1), skills.get(2), "Inna " + UUID.randomUUID())));
        UUID twoOfFive = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(skills.get(0), skills.get(1))));

        UUID request = data.publishedRequest(data.recruiter(), RequestSpec.remote(skills));

        assertThat(data.matchedCandidateUsers(request)).containsExactly(threeOfFive).doesNotContain(twoOfFive);
        assertThat(jdbcTemplate.queryForMap("SELECT matched_skill_count, required_skill_count, status FROM candidate_match WHERE hiring_request_id = ?", request))
                .containsEntry("matched_skill_count", 3).containsEntry("required_skill_count", 5).containsEntry("status", "PROPOSED");
    }

    @Test
    void matchesWithinRadiusOrWhenCandidateRelocatesAndOnlyInAcceptedWorkMode() {
        List<String> skills = data.uniqueSkills(1);
        UUID wieliczka = data.candidateWith(ProfileSpec.onsiteIn(WIELICZKA, skills));
        UUID bochnia = data.candidateWith(ProfileSpec.onsiteIn(BOCHNIA, skills));
        UUID relocatingFromGdansk = data.candidateWith(ProfileSpec.onsiteIn(GDANSK, skills).relocating());
        UUID remoteOnlyInKrakow = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, skills));

        UUID request = data.publishedRequest(data.recruiter(), RequestSpec.onsite(skills, KRAKOW, 25));

        assertThat(data.matchedCandidateUsers(request))
                .containsExactlyInAnyOrder(wieliczka, relocatingFromGdansk)
                .doesNotContain(bochnia, remoteOnlyInKrakow);
    }

    @Test
    void ignoresLocationForRemoteWork() {
        List<String> skills = data.uniqueSkills(1);
        UUID inGdansk = data.candidateWith(ProfileSpec.remoteIn(GDANSK, skills));

        UUID request = data.publishedRequest(data.recruiter(), RequestSpec.remote(skills));

        assertThat(data.matchedCandidateUsers(request)).containsExactly(inGdansk);
    }

    @Test
    void requiresMinimumEducationAnyListedFieldAndMinimumExperience() {
        List<String> skills = data.uniqueSkills(1);
        ProfileSpec remote = ProfileSpec.remoteIn(KRAKOW, skills);
        UUID meetsAll = data.candidateWith(remote.withEducation(EducationLevel.MASTER, "0613", ExperienceRange.FIVE_TO_TEN_YEARS));
        UUID otherField = data.candidateWith(remote.withEducation(EducationLevel.MASTER, "0611", ExperienceRange.FIVE_TO_TEN_YEARS));
        UUID lowerLevel = data.candidateWith(remote.withEducation(EducationLevel.SECONDARY, null, ExperienceRange.FIVE_TO_TEN_YEARS));
        UUID tooLittleExperience = data.candidateWith(remote.withEducation(EducationLevel.BACHELOR, "0612", ExperienceRange.ONE_TO_THREE_YEARS));
        UUID nothingGiven = data.candidateWith(remote);

        UUID request = data.publishedRequest(data.recruiter(), new RequestSpec(skills, WorkMode.REMOTE, null, null,
                EducationLevel.BACHELOR, Set.of("0613", "0612"), ExperienceRange.THREE_TO_FIVE_YEARS));

        assertThat(data.matchedCandidateUsers(request)).containsExactly(meetsAll)
                .doesNotContain(otherField, lowerLevel, tooLittleExperience, nothingGiven);
    }

    @Test
    void matchesCandidateWhoCompletesProfileAfterPublicationButSkipsIncompleteProfiles() {
        List<String> skills = data.uniqueSkills(2);
        UUID candidate = data.candidateWith(new ProfileSpec(skills, KRAKOW, false, Set.of(), null, null, null));
        UUID request = data.publishedRequest(data.recruiter(), RequestSpec.remote(skills));
        assertThat(data.matchedCandidateUsers(request)).isEmpty();

        data.update(candidate, ProfileSpec.remoteIn(KRAKOW, skills));

        assertThat(data.matchedCandidateUsers(request)).containsExactly(candidate);
    }

    @Test
    void skipsClosedAndExpiredRequestsWhenProfileChanges() {
        List<String> skills = data.uniqueSkills(1);
        UUID recruiter = data.recruiter();
        UUID closedRequest = data.publishedRequest(recruiter, RequestSpec.remote(skills));
        UUID expiredRequest = data.publishedRequest(recruiter, RequestSpec.remote(skills));
        data.close(recruiter, closedRequest);
        jdbcTemplate.update("UPDATE matching_request SET open_until = current_date - 2 WHERE hiring_request_id = ?", expiredRequest);

        data.candidateWith(ProfileSpec.remoteIn(KRAKOW, skills));

        assertThat(data.matchedCandidateUsers(closedRequest)).isEmpty();
        assertThat(data.matchedCandidateUsers(expiredRequest)).isEmpty();
    }

    @Test
    void keepsExistingMatchWhenCandidateNoLongerFits() {
        List<String> skills = data.uniqueSkills(1);
        UUID candidate = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, skills));
        UUID request = data.publishedRequest(data.recruiter(), RequestSpec.remote(skills));

        data.update(candidate, ProfileSpec.remoteIn(KRAKOW, data.uniqueSkills(1)));

        assertThat(data.matchedCandidateUsers(request)).containsExactly(candidate);
    }

    @Test
    void ignoresRedeliveredPublicationAndOutdatedProfileVersion() {
        List<String> skills = data.uniqueSkills(1);
        UUID candidate = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, skills));
        UUID candidateId = data.candidateIdOf(candidate);
        String outdatedProfile = payloadOf(CandidateProfileChangedEvent.class, "candidateId", candidateId);
        data.update(candidate, ProfileSpec.remoteIn(KRAKOW, skills).relocating());
        UUID request = data.publishedRequest(data.recruiter(), RequestSpec.remote(skills));
        String publication = payloadOf(HiringRequestPublishedEvent.class, "criteria,hiringRequestId", request);

        send(HiringRequestPublishedEvent.EXCHANGE, HiringRequestPublishedEvent.ROUTING_KEY, publication.replaceFirst(
                "\"eventId\":\\s*\"[^\"]+\"", "\"eventId\": \"" + UUID.randomUUID() + "\""));
        send(CandidateProfileChangedEvent.EXCHANGE, CandidateProfileChangedEvent.ROUTING_KEY, outdatedProfile.replaceFirst(
                "\"eventId\":\\s*\"[^\"]+\"", "\"eventId\": \"" + UUID.randomUUID() + "\""));

        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).until(() -> data.matchedCandidateUsers(request).size() == 1);
        assertThat(jdbcTemplate.queryForObject("SELECT willing_to_relocate FROM matching_candidate WHERE candidate_id = ?",
                Boolean.class, candidateId)).isTrue();
    }

    @Test
    void showsMatchCountsOnlyForOwnPublishedRequests() throws Exception {
        List<String> skills = data.uniqueSkills(1);
        data.candidateWith(ProfileSpec.remoteIn(KRAKOW, skills));
        data.candidateWith(ProfileSpec.remoteIn(GDANSK, skills));
        UUID recruiter = data.recruiter();
        UUID request = data.publishedRequest(recruiter, RequestSpec.remote(skills));
        UUID unmatchedRequest = data.publishedRequest(recruiter, RequestSpec.remote(data.uniqueSkills(1)));

        mockMvc.perform(get("/api/matching/hiring-requests/summary")
                        .param("hiringRequestIds", request.toString(), unmatchedRequest.toString(), UUID.randomUUID().toString())
                        .with(user(recruiter, "ROLE_RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[?(@.hiringRequestId == '%s')].matchedCandidates".formatted(request)).value(2))
                .andExpect(jsonPath("$[?(@.hiringRequestId == '%s')].matchedCandidates".formatted(unmatchedRequest)).value(0));
        mockMvc.perform(get("/api/matching/hiring-requests/summary").param("hiringRequestIds", request.toString())
                        .with(user(data.recruiter(), "ROLE_RECRUITER")))
                .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get("/api/matching/hiring-requests/summary").param("hiringRequestIds", request.toString())
                        .with(user(recruiter, "ROLE_CANDIDATE")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/matching/hiring-requests/summary").with(user(recruiter, "ROLE_RECRUITER")))
                .andExpect(status().isBadRequest());
    }

    private String payloadOf(Class<?> eventType, String jsonPath, UUID value) {
        return jdbcTemplate.queryForObject(
                "SELECT payload::text FROM outbox_event WHERE event_type = ? AND payload #>> string_to_array(?, ',') = ? ORDER BY sequence_number LIMIT 1",
                String.class, eventType.getName(), jsonPath, value.toString());
    }

    private void send(String exchange, String routingKey, String payload) {
        rabbitTemplate.send(exchange, routingKey, MessageBuilder.withBody(payload.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .build());
    }

    private static RequestPostProcessor user(UUID userId, String role) {
        return jwt().jwt(token -> token.subject(userId.toString())).authorities(new SimpleGrantedAuthority(role));
    }
}
