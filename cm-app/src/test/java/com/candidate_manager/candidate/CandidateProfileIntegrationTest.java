package com.candidate_manager.candidate;

import com.candidate_manager.KeycloakTestContainer;
import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.candidate.application.CandidateProfileService;
import com.candidate_manager.shared.config.messaging.outbox.OutboxRelay;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static com.candidate_manager.auth.UniqueClientAddress.fromUniqueClientAddress;
import static com.candidate_manager.messaging.OutboxRelayTestSupport.relayAllPendingEvents;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CandidateProfileIntegrationTest {

    private static final String OWN_PROFILE = "/api/candidates/me";
    private static final String PASSWORD = "Secret-pass-1";
    private static final long KRAKOW = 3094802L;
    private static final String JAVA = "http://data.europa.eu/esco/skill/19a8293b-8e95-4de3-983f-77484079c389";
    private static final String PROJECT_MANAGEMENT = "http://data.europa.eu/esco/skill/7111b95d-0ce3-441a-9d92-4c75d05c4388";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CandidateProfileService candidateProfileService;

    @Autowired
    private OutboxRelay outboxRelay;

    @Autowired
    private KeycloakTestContainer keycloak;

    @Test
    void registeredCandidateReadsOwnProfileWithKeycloakToken() throws Exception {
        String username = "user" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        mockMvc.perform(post("/api/auth/register/candidate").with(fromUniqueClientAddress()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"username": "%s", "email": "%s@example.com", "password": "%s", "firstName": "Jan", "lastName": "Kowalski"}
                        """.formatted(username, username, PASSWORD)))
                .andExpect(status().isCreated());
        relayAllPendingEvents(outboxRelay);
        UUID userId = keycloak.userIdOf(username);
        await().atMost(Duration.ofSeconds(10)).until(() -> profileExists(userId));

        mockMvc.perform(get(OWN_PROFILE)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + keycloak.loginThroughWebClient(username, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(username + "@example.com"))
                .andExpect(jsonPath("$.firstName").value("Jan"))
                .andExpect(jsonPath("$.lastName").value("Kowalski"))
                .andExpect(jsonPath("$.phoneNumber").isEmpty())
                .andExpect(jsonPath("$.complete").value(false))
                .andExpect(jsonPath("$.skills").isEmpty())
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void answersNotFoundWhenProfileDoesNotExistYet() throws Exception {
        UUID userId = UUID.randomUUID();

        mockMvc.perform(get(OWN_PROFILE).with(candidate(userId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
        updateProfile(userId, validUpdate(0)).andExpect(status().isNotFound());
    }

    @Test
    void rejectsRequestsWithoutToken() throws Exception {
        mockMvc.perform(get(OWN_PROFILE)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(OWN_PROFILE).contentType(MediaType.APPLICATION_JSON).content(json(validUpdate(0))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void forbidsRecruiterToUseCandidateProfile() throws Exception {
        UUID userId = createProfile();

        mockMvc.perform(get(OWN_PROFILE).with(recruiter(userId))).andExpect(status().isForbidden());
        mockMvc.perform(put(OWN_PROFILE).with(recruiter(userId))
                        .contentType(MediaType.APPLICATION_JSON).content(json(validUpdate(0))))
                .andExpect(status().isForbidden());
        assertThat(profileRow(userId)).containsEntry("first_name", "Jan");
    }

    @Test
    void updatesAllEditableFieldsAndReturnsNextVersion() throws Exception {
        UUID userId = createProfile();

        updateProfile(userId, validUpdate(0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Anna"))
                .andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(get(OWN_PROFILE).with(candidate(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Anna"))
                .andExpect(jsonPath("$.lastName").value("Nowak"))
                .andExpect(jsonPath("$.phoneNumber").value("+48123456789"))
                .andExpect(jsonPath("$.city.name").value("Kraków"))
                .andExpect(jsonPath("$.city.voivodeship").value("małopolskie"))
                .andExpect(jsonPath("$.willingToRelocate").value(true))
                .andExpect(jsonPath("$.workModes", contains("HYBRID", "REMOTE")))
                .andExpect(jsonPath("$.skills[*].label", contains("Java (programowanie komputerowe)", "zarządzanie projektami")))
                .andExpect(jsonPath("$.skills[*].verified", contains(true, true)))
                .andExpect(jsonPath("$.education.level").value("MASTER"))
                .andExpect(jsonPath("$.education.fieldOfStudy.name").value("Tworzenie i analizowanie oprogramowania i aplikacji"))
                .andExpect(jsonPath("$.experience").value("THREE_TO_FIVE_YEARS"))
                .andExpect(jsonPath("$.complete").value(true))
                .andExpect(jsonPath("$.version").value(1));
        updateProfile(userId, validUpdate(1)).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void stripsTextAndClearsOptionalFieldsWhenBlankOrMissing() throws Exception {
        UUID userId = createProfile();
        updateProfile(userId, validUpdate(0)).andExpect(status().isOk());
        Map<String, Object> update = new HashMap<>();
        update.put("firstName", "  Ewa  ");
        update.put("lastName", "Nowak");
        update.put("phoneNumber", "");
        update.put("version", 1);

        updateProfile(userId, update)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.complete").value(false));

        assertThat(profileRow(userId))
                .containsEntry("first_name", "Ewa")
                .containsEntry("phone_number", null)
                .containsEntry("city_id", null)
                .containsEntry("willing_to_relocate", false)
                .containsEntry("education_level", null)
                .containsEntry("field_of_study_code", null)
                .containsEntry("experience", null);
        assertThat(skillIdsOf(userId)).isEmpty();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM candidate_work_mode WHERE candidate_id = ?",
                Integer.class, candidateIdOf(userId))).isZero();
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("invalidFieldValues")
    void rejectsInvalidFieldValue(String field, Object invalidValue) throws Exception {
        UUID userId = createProfile();
        Map<String, Object> update = validUpdate(0);
        update.put(field, invalidValue);

        updateProfile(userId, update)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem(startsWith(field))));

        assertThat(profileRow(userId)).containsEntry("first_name", "Jan").containsEntry("version", 0L);
    }

    static Stream<Arguments> invalidFieldValues() {
        return Stream.of(
                Arguments.of("firstName", "   "),
                Arguments.of("firstName", "a".repeat(256)),
                Arguments.of("lastName", null),
                Arguments.of("phoneNumber", "123456789"),
                Arguments.of("phoneNumber", "+48 123 456 789"),
                Arguments.of("phoneNumber", "+0123456789"),
                Arguments.of("phoneNumber", "+1234567890123456"),
                Arguments.of("cityId", 1L),
                Arguments.of("workModes", List.of("ANYWHERE")),
                Arguments.of("skillIds", List.of(UUID.randomUUID().toString())),
                Arguments.of("customSkills", List.of("   ")),
                Arguments.of("customSkills", List.of("!!!")),
                Arguments.of("customSkills", List.of("a".repeat(101))),
                Arguments.of("customSkills", IntStream.rangeClosed(1, 11).mapToObj(number -> "Skill " + number).toList()),
                Arguments.of("educationLevel", "PRIMARY"),
                Arguments.of("fieldOfStudyCode", "0610"),
                Arguments.of("fieldOfStudyCode", "61"),
                Arguments.of("experience", "LOTS"),
                Arguments.of("version", null));
    }

    @Test
    void ignoresEmailAndUserIdSentByCandidate() throws Exception {
        UUID userId = createProfile();
        Map<String, Object> update = validUpdate(0);
        update.put("email", "changed@example.com");
        update.put("userId", UUID.randomUUID().toString());

        updateProfile(userId, update).andExpect(status().isOk());

        assertThat(profileRow(userId)).containsEntry("email", emailOf(userId)).containsEntry("user_id", userId);
    }

    @Test
    void changesOnlyProfileOfAuthenticatedCandidate() throws Exception {
        UUID userId = createProfile();
        UUID otherUserId = createProfile();

        updateProfile(userId, validUpdate(0)).andExpect(status().isOk());

        assertThat(profileRow(otherUserId)).containsEntry("first_name", "Jan").containsEntry("version", 0L);
    }

    @Test
    void rejectsUpdateBasedOnOutdatedVersion() throws Exception {
        UUID userId = createProfile();
        updateProfile(userId, validUpdate(0)).andExpect(status().isOk());
        Map<String, Object> outdatedUpdate = validUpdate(0);
        outdatedUpdate.put("firstName", "Outdated");

        updateProfile(userId, outdatedUpdate)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        assertThat(profileRow(userId)).containsEntry("first_name", "Anna").containsEntry("version", 1L);
    }

    @Test
    void rejectsFieldOfStudyWithoutEducationLevel() throws Exception {
        UUID userId = createProfile();
        Map<String, Object> update = validUpdate(0);
        update.remove("educationLevel");

        updateProfile(userId, update)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("fieldOfStudyCode")));
    }

    @Test
    void rejectsMoreThanFiftySkillsIncludingCustomOnes() throws Exception {
        UUID userId = createProfile();
        Map<String, Object> update = validUpdate(0);
        update.put("skillIds", jdbcTemplate.queryForList(
                "SELECT id FROM skill WHERE esco_uri IS NOT NULL ORDER BY id LIMIT 50", UUID.class));
        update.put("customSkills", List.of("Tworzenie dashboardów w Superset " + UUID.randomUUID()));

        updateProfile(userId, update)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("customSkills")));
        assertThat(skillIdsOf(userId)).isEmpty();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM skill WHERE preferred_label LIKE 'Tworzenie dashboardów w Superset %'",
                Integer.class)).isZero();
    }

    @Test
    void storesCustomSkillOnceForAllCandidatesAndHidesItFromSuggestions() throws Exception {
        String customSkill = "Obsługa wózka widłowego " + uniqueWord();
        UUID firstUserId = createProfile();
        UUID secondUserId = createProfile();
        Map<String, Object> firstUpdate = validUpdate(0);
        firstUpdate.put("customSkills", List.of("  " + customSkill + "  "));
        Map<String, Object> secondUpdate = validUpdate(0);
        secondUpdate.put("customSkills", List.of(customSkill.toUpperCase().replace("Ó", "O")));

        updateProfile(firstUserId, firstUpdate)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills[?(@.verified == false)].label", contains(customSkill)));
        updateProfile(secondUserId, secondUpdate).andExpect(status().isOk());

        assertThat(skillIdsOf(firstUserId)).isEqualTo(skillIdsOf(secondUserId)).hasSize(3);
        mockMvc.perform(get("/api/catalog/skills").param("keyword", customSkill).with(candidate(firstUserId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].label", not(hasItem(customSkill))));
    }

    @Test
    void usesCatalogSkillWhenCustomEntryMatchesItsLabel() throws Exception {
        UUID userId = createProfile();
        Map<String, Object> update = validUpdate(0);
        update.put("skillIds", List.of());
        update.put("customSkills", List.of("java"));

        updateProfile(userId, update)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills[*].label", contains("Java (programowanie komputerowe)")))
                .andExpect(jsonPath("$.skills[0].verified").value(true));
    }

    private ResultActions updateProfile(UUID userId, Map<String, Object> update) throws Exception {
        return mockMvc.perform(put(OWN_PROFILE).with(candidate(userId))
                .contentType(MediaType.APPLICATION_JSON).content(json(update)));
    }

    private UUID createProfile() {
        UUID userId = UUID.randomUUID();
        candidateProfileService.createProfile(userId, emailOf(userId), "Jan", "Kowalski");
        return userId;
    }

    private boolean profileExists(UUID userId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM candidate WHERE user_id = ?", Integer.class, userId) == 1;
    }

    private UUID candidateIdOf(UUID userId) {
        return jdbcTemplate.queryForObject("SELECT id FROM candidate WHERE user_id = ?", UUID.class, userId);
    }

    private List<UUID> skillIdsOf(UUID userId) {
        return jdbcTemplate.queryForList("SELECT skill_id FROM candidate_skill WHERE candidate_id = ? ORDER BY skill_id",
                UUID.class, candidateIdOf(userId));
    }

    private UUID skillWithUri(String escoUri) {
        return jdbcTemplate.queryForObject("SELECT id FROM skill WHERE esco_uri = ?", UUID.class, escoUri);
    }

    private static String uniqueWord() {
        return UUID.randomUUID().toString().replaceAll("[^a-f]", "");
    }

    private Map<String, Object> profileRow(UUID userId) {
        return jdbcTemplate.queryForMap("SELECT * FROM candidate WHERE user_id = ?", userId);
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private static String emailOf(UUID userId) {
        return userId + "@example.com";
    }

    private Map<String, Object> validUpdate(long version) {
        Map<String, Object> update = new HashMap<>();
        update.put("firstName", "Anna");
        update.put("lastName", "Nowak");
        update.put("phoneNumber", "+48123456789");
        update.put("cityId", KRAKOW);
        update.put("willingToRelocate", true);
        update.put("workModes", List.of("REMOTE", "HYBRID", "REMOTE"));
        update.put("skillIds", List.of(skillWithUri(PROJECT_MANAGEMENT), skillWithUri(JAVA)));
        update.put("educationLevel", "MASTER");
        update.put("fieldOfStudyCode", "0613");
        update.put("experience", "THREE_TO_FIVE_YEARS");
        update.put("version", version);
        return update;
    }

    private static RequestPostProcessor candidate(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CANDIDATE"));
    }

    private static RequestPostProcessor recruiter(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_RECRUITER"));
    }
}
