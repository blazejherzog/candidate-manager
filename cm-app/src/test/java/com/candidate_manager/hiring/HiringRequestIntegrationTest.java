package com.candidate_manager.hiring;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.employer.application.EmployerProfileService;
import com.candidate_manager.employer.domain.EmployerDetails;
import com.fasterxml.jackson.databind.JsonNode;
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

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HiringRequestIntegrationTest {

    private static final String HIRING_REQUESTS = "/api/hiring-requests";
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
    private EmployerProfileService employerProfileService;

    @Autowired
    private Clock businessClock;

    @Test
    void createsDraftWithPositionNameOnly() throws Exception {
        UUID recruiterId = recruiterWithCompany();

        mockMvc.perform(post(HIRING_REQUESTS).with(recruiter(recruiterId))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"positionName\": \"  Magazynier  \"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, startsWith("http://localhost/api/hiring-requests/")))
                .andExpect(jsonPath("$.positionName").value("Magazynier"))
                .andExpect(jsonPath("$.state").value("DRAFT"))
                .andExpect(jsonPath("$.skills").isEmpty())
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void savesWholeDraftWithCatalogNamesAndCustomSkill() throws Exception {
        UUID recruiterId = recruiterWithCompany();
        JsonNode draft = createDraft(recruiterId, "Kierownik projektu IT");
        String customSkill = "Prowadzenie sprintów w Jira " + UUID.randomUUID();
        Map<String, Object> content = completeContent(draft.get("version").asLong());
        content.put("customSkills", List.of(customSkill));

        update(recruiterId, draft, content)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills[*].label", hasItem("Java (programowanie komputerowe)")))
                .andExpect(jsonPath("$.skills[?(@.verified == false)].label", contains(customSkill)))
                .andExpect(jsonPath("$.workMode").value("HYBRID"))
                .andExpect(jsonPath("$.city.name").value("Kraków"))
                .andExpect(jsonPath("$.radiusKm").value(50))
                .andExpect(jsonPath("$.minEducationLevel").value("BACHELOR"))
                .andExpect(jsonPath("$.fieldsOfStudy[*].code", contains("0612", "0613")))
                .andExpect(jsonPath("$.minExperience").value("ONE_TO_THREE_YEARS"))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void publishesCompleteDraftForSixtyDaysAndFreezesIt() throws Exception {
        UUID recruiterId = recruiterWithCompany();
        JsonNode draft = savedCompleteDraft(recruiterId);

        JsonNode published = json(publish(recruiterId, draft)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("OPEN"))
                .andExpect(jsonPath("$.openUntil").value(LocalDate.now(businessClock).plusDays(60).toString())));

        update(recruiterId, published, completeContent(published.get("version").asLong())).andExpect(status().isConflict());
        publish(recruiterId, published).andExpect(status().isConflict());
        mockMvc.perform(delete(HIRING_REQUESTS + "/" + published.get("id").asText())
                        .param("version", published.get("version").asText()).with(recruiter(recruiterId)))
                .andExpect(status().isConflict());
    }

    @Test
    void namesEverythingMissingBeforePublishing() throws Exception {
        UUID recruiterId = recruiterWithoutCompany();
        JsonNode draft = createDraft(recruiterId, "Spawacz");

        publish(recruiterId, draft)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("skillIds", "workMode", "companyName")));
        assertThat(statusOf(draft)).isEqualTo("DRAFT");
    }

    @Test
    void requiresCityAndRadiusOnlyOutsideRemoteWork() throws Exception {
        UUID recruiterId = recruiterWithCompany();
        JsonNode onsiteDraft = createDraft(recruiterId, "Spawacz");
        Map<String, Object> onsite = completeContent(0);
        onsite.put("workMode", "ONSITE");
        onsite.remove("cityId");
        onsite.remove("radiusKm");
        JsonNode savedOnsite = json(update(recruiterId, onsiteDraft, onsite).andExpect(status().isOk()));

        publish(recruiterId, savedOnsite)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("cityId", "radiusKm")));

        Map<String, Object> remote = completeContent(savedOnsite.get("version").asLong());
        remote.put("workMode", "REMOTE");
        remote.remove("cityId");
        remote.remove("radiusKm");
        JsonNode savedRemote = json(update(recruiterId, savedOnsite, remote).andExpect(status().isOk()));
        publish(recruiterId, savedRemote).andExpect(status().isOk());
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("invalidFieldValues")
    void rejectsInvalidFieldValue(String field, Object invalidValue) throws Exception {
        UUID recruiterId = recruiterWithCompany();
        JsonNode draft = createDraft(recruiterId, "Spawacz");
        Map<String, Object> content = completeContent(0);
        content.put(field, invalidValue);

        update(recruiterId, draft, content)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem(startsWith(field))));
        assertThat(versionOf(draft)).isZero();
    }

    static Stream<Arguments> invalidFieldValues() {
        return Stream.of(
                Arguments.of("positionName", " "),
                Arguments.of("positionName", "a".repeat(121)),
                Arguments.of("description", "a".repeat(1001)),
                Arguments.of("skillIds", List.of(UUID.randomUUID().toString())),
                Arguments.of("customSkills", List.of("!!!")),
                Arguments.of("workMode", "ANYWHERE"),
                Arguments.of("cityId", 1L),
                Arguments.of("radiusKm", 30),
                Arguments.of("fieldOfStudyCodes", List.of("0610")),
                Arguments.of("fieldOfStudyCodes", List.of("61")),
                Arguments.of("minEducationLevel", "PRIMARY"),
                Arguments.of("version", null));
    }

    @Test
    void rejectsFieldsOfStudyWithoutEducationLevelAndMoreThanTwentySkills() throws Exception {
        UUID recruiterId = recruiterWithCompany();
        JsonNode draft = createDraft(recruiterId, "Spawacz");
        Map<String, Object> withoutLevel = completeContent(0);
        withoutLevel.remove("minEducationLevel");
        Map<String, Object> tooManySkills = completeContent(0);
        tooManySkills.put("skillIds", jdbcTemplate.queryForList(
                "SELECT id FROM skill WHERE esco_uri IS NOT NULL ORDER BY id LIMIT 20", UUID.class));
        tooManySkills.put("customSkills", List.of("Spawanie łukowe " + UUID.randomUUID()));

        update(recruiterId, draft, withoutLevel)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("fieldOfStudyCodes")));
        update(recruiterId, draft, tooManySkills)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("customSkills")));
    }

    @Test
    void closesOpenRequestButNotDraft() throws Exception {
        UUID recruiterId = recruiterWithCompany();
        JsonNode draft = savedCompleteDraft(recruiterId);
        close(recruiterId, draft).andExpect(status().isConflict());

        JsonNode published = json(publish(recruiterId, draft).andExpect(status().isOk()));

        close(recruiterId, published)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CLOSED"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty());
    }

    @Test
    void showsPublishedRequestAsExpiredAfterItsLastDayAndFiltersByState() throws Exception {
        UUID recruiterId = recruiterWithCompany();
        JsonNode draft = savedCompleteDraft(recruiterId);
        JsonNode lastDay = json(publish(recruiterId, savedCompleteDraft(recruiterId)).andExpect(status().isOk()));
        JsonNode expired = json(publish(recruiterId, savedCompleteDraft(recruiterId)).andExpect(status().isOk()));
        LocalDate today = LocalDate.now(businessClock);
        jdbcTemplate.update("UPDATE hiring_request SET open_until = ? WHERE id = ?", today, UUID.fromString(lastDay.get("id").asText()));
        jdbcTemplate.update("UPDATE hiring_request SET open_until = ? WHERE id = ?", today.minusDays(1), UUID.fromString(expired.get("id").asText()));

        mockMvc.perform(get(HIRING_REQUESTS + "/" + expired.get("id").asText()).with(recruiter(recruiterId)))
                .andExpect(jsonPath("$.state").value("EXPIRED"));
        listIds(recruiterId, "OPEN").andExpect(jsonPath("$.items[*].id", contains(lastDay.get("id").asText())));
        listIds(recruiterId, "EXPIRED").andExpect(jsonPath("$.items[*].id", contains(expired.get("id").asText())));
        listIds(recruiterId, "DRAFT").andExpect(jsonPath("$.items[*].id", contains(draft.get("id").asText())));
        listIds(recruiterId, null)
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].id").value(expired.get("id").asText()))
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void duplicatesPublishedRequestAsNewDraft() throws Exception {
        UUID recruiterId = recruiterWithCompany();
        JsonNode published = json(publish(recruiterId, savedCompleteDraft(recruiterId)).andExpect(status().isOk()));

        mockMvc.perform(post(HIRING_REQUESTS + "/" + published.get("id").asText() + "/duplicate").with(recruiter(recruiterId)))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, endsWith("/api/hiring-requests/" + idOfNewest(recruiterId))))
                .andExpect(jsonPath("$.state").value("DRAFT"))
                .andExpect(jsonPath("$.positionName").value(published.get("positionName").asText()))
                .andExpect(jsonPath("$.skills", hasSize(published.get("skills").size())))
                .andExpect(jsonPath("$.publishedAt").isEmpty());
    }

    @Test
    void deletesDraftWithCurrentVersionOnly() throws Exception {
        UUID recruiterId = recruiterWithCompany();
        JsonNode draft = savedCompleteDraft(recruiterId);
        String path = HIRING_REQUESTS + "/" + draft.get("id").asText();

        mockMvc.perform(delete(path).param("version", "0").with(recruiter(recruiterId))).andExpect(status().isConflict());
        mockMvc.perform(delete(path).param("version", draft.get("version").asText()).with(recruiter(recruiterId)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(path).with(recruiter(recruiterId))).andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM hiring_request_skill WHERE hiring_request_id = ?",
                Integer.class, UUID.fromString(draft.get("id").asText()))).isZero();
    }

    @Test
    void hidesRequestsOfOtherRecruitersAndRejectsCandidates() throws Exception {
        UUID ownerId = recruiterWithCompany();
        UUID otherRecruiterId = recruiterWithCompany();
        JsonNode draft = savedCompleteDraft(ownerId);
        String path = HIRING_REQUESTS + "/" + draft.get("id").asText();

        mockMvc.perform(get(path).with(recruiter(otherRecruiterId))).andExpect(status().isNotFound());
        update(otherRecruiterId, draft, completeContent(draft.get("version").asLong())).andExpect(status().isNotFound());
        publish(otherRecruiterId, draft).andExpect(status().isNotFound());
        listIds(otherRecruiterId, null).andExpect(jsonPath("$.items", hasSize(0)));
        mockMvc.perform(get(path).with(jwt().jwt(token -> token.subject(ownerId.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_CANDIDATE"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(HIRING_REQUESTS)).andExpect(status().isUnauthorized());
        assertThat(statusOf(draft)).isEqualTo("DRAFT");
    }

    @Test
    void rejectsPagesOutsideLimits() throws Exception {
        UUID recruiterId = recruiterWithCompany();

        mockMvc.perform(get(HIRING_REQUESTS).param("size", "101").with(recruiter(recruiterId))).andExpect(status().isBadRequest());
        mockMvc.perform(get(HIRING_REQUESTS).param("page", "10001").with(recruiter(recruiterId))).andExpect(status().isBadRequest());
        mockMvc.perform(get(HIRING_REQUESTS).param("state", "ARCHIVED").with(recruiter(recruiterId))).andExpect(status().isBadRequest());
    }

    private JsonNode savedCompleteDraft(UUID recruiterId) throws Exception {
        JsonNode draft = createDraft(recruiterId, "Programista Java " + UUID.randomUUID().toString().substring(0, 8));
        return json(update(recruiterId, draft, completeContent(draft.get("version").asLong())).andExpect(status().isOk()));
    }

    private JsonNode createDraft(UUID recruiterId, String positionName) throws Exception {
        return json(mockMvc.perform(post(HIRING_REQUESTS).with(recruiter(recruiterId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("positionName", positionName))))
                .andExpect(status().isCreated()));
    }

    private ResultActions update(UUID recruiterId, JsonNode request, Map<String, Object> content) throws Exception {
        Map<String, Object> body = new HashMap<>(content);
        body.putIfAbsent("positionName", request.get("positionName").asText());
        return mockMvc.perform(put(HIRING_REQUESTS + "/" + request.get("id").asText()).with(recruiter(recruiterId))
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions publish(UUID recruiterId, JsonNode request) throws Exception {
        return mockMvc.perform(post(HIRING_REQUESTS + "/" + request.get("id").asText() + "/publish").with(recruiter(recruiterId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\": " + request.get("version").asLong() + "}"));
    }

    private ResultActions close(UUID recruiterId, JsonNode request) throws Exception {
        return mockMvc.perform(post(HIRING_REQUESTS + "/" + request.get("id").asText() + "/close").with(recruiter(recruiterId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\": " + request.get("version").asLong() + "}"));
    }

    private ResultActions listIds(UUID recruiterId, String state) throws Exception {
        var request = get(HIRING_REQUESTS).with(recruiter(recruiterId));
        if (state != null) {
            request.param("state", state);
        }
        return mockMvc.perform(request).andExpect(status().isOk());
    }

    private Map<String, Object> completeContent(long version) {
        Map<String, Object> content = new HashMap<>();
        content.put("description", "Zespół rozwija system magazynowy.");
        content.put("skillIds", List.of(skillWithUri(JAVA), skillWithUri(PROJECT_MANAGEMENT)));
        content.put("workMode", "HYBRID");
        content.put("cityId", KRAKOW);
        content.put("radiusKm", 50);
        content.put("minEducationLevel", "BACHELOR");
        content.put("fieldOfStudyCodes", List.of("0613", "0612", "0613"));
        content.put("minExperience", "ONE_TO_THREE_YEARS");
        content.put("version", version);
        return content;
    }

    private UUID recruiterWithCompany() {
        UUID userId = recruiterWithoutCompany();
        employerProfileService.updateProfile(userId,
                new EmployerDetails("Ewa", "Zielińska", null, "Acme " + userId, null, null, null), 0);
        return userId;
    }

    private UUID recruiterWithoutCompany() {
        UUID userId = UUID.randomUUID();
        employerProfileService.createProfile(userId, userId + "@example.com", "Ewa", "Zielińska");
        return userId;
    }

    private UUID skillWithUri(String escoUri) {
        return jdbcTemplate.queryForObject("SELECT id FROM skill WHERE esco_uri = ?", UUID.class, escoUri);
    }

    private String statusOf(JsonNode request) {
        return jdbcTemplate.queryForObject("SELECT status FROM hiring_request WHERE id = ?", String.class,
                UUID.fromString(request.get("id").asText()));
    }

    private long versionOf(JsonNode request) {
        return jdbcTemplate.queryForObject("SELECT version FROM hiring_request WHERE id = ?", Long.class,
                UUID.fromString(request.get("id").asText()));
    }

    private String idOfNewest(UUID recruiterId) {
        return jdbcTemplate.queryForObject(
                "SELECT id::text FROM hiring_request WHERE recruiter_user_id = ? ORDER BY created_at DESC LIMIT 1",
                String.class, recruiterId);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static RequestPostProcessor recruiter(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_RECRUITER"));
    }
}
