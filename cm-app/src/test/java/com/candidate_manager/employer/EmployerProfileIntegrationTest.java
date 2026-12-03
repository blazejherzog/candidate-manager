package com.candidate_manager.employer;

import com.candidate_manager.KeycloakTestContainer;
import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.employer.application.EmployerProfileService;
import com.candidate_manager.shared.config.messaging.outbox.OutboxRelay;
import com.candidate_manager.shared.event.RecruiterRegisteredEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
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

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static com.candidate_manager.auth.UniqueClientAddress.fromUniqueClientAddress;
import static com.candidate_manager.messaging.OutboxRelayTestSupport.relayAllPendingEvents;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasItem;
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
class EmployerProfileIntegrationTest {

    private static final String OWN_PROFILE = "/api/employers/me";
    private static final String PASSWORD = "Secret-pass-1";
    private static final long WROCLAW = 3081368L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OutboxRelay outboxRelay;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private KeycloakTestContainer keycloak;

    @Autowired
    private EmployerProfileService employerProfileService;

    @Test
    void createsEmployerProfileOnceForRegisteredRecruiter() throws Exception {
        String username = "recruiter" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        mockMvc.perform(post("/api/auth/register/recruiter").with(fromUniqueClientAddress()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"username": "%s", "email": "%s@example.com", "password": "%s", "firstName": "Piotr", "lastName": "Zieliński"}
                        """.formatted(username, username, PASSWORD)))
                .andExpect(status().isCreated());
        relayAllPendingEvents(outboxRelay);
        UUID userId = keycloak.userIdOf(username);
        await().atMost(Duration.ofSeconds(10)).until(() -> employerCount(userId) == 1);

        rabbitTemplate.send(RecruiterRegisteredEvent.EXCHANGE, RecruiterRegisteredEvent.ROUTING_KEY,
                MessageBuilder.withBody(registeredEventPayload(username).getBytes(StandardCharsets.UTF_8))
                        .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                        .build());

        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).until(() -> employerCount(userId) == 1);
        mockMvc.perform(get(OWN_PROFILE)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + keycloak.loginThroughWebClient(username, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Piotr"))
                .andExpect(jsonPath("$.lastName").value("Zieliński"))
                .andExpect(jsonPath("$.companyName").isEmpty())
                .andExpect(jsonPath("$.complete").value(false))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void updatesCompanyDetailsAndRecruiterName() throws Exception {
        UUID userId = createProfile();

        updateProfile(userId, validUpdate(0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyName").value("Acme Logistyka"))
                .andExpect(jsonPath("$.companyDescription").value("Magazyny i transport w całej Polsce."))
                .andExpect(jsonPath("$.website").value("https://acme.example.com"))
                .andExpect(jsonPath("$.city.name").value("Wrocław"))
                .andExpect(jsonPath("$.firstName").value("Ewa"))
                .andExpect(jsonPath("$.complete").value(true))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void rejectsUpdateBasedOnOutdatedVersion() throws Exception {
        UUID userId = createProfile();
        updateProfile(userId, validUpdate(0)).andExpect(status().isOk());

        updateProfile(userId, validUpdate(0)).andExpect(status().isConflict());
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
    }

    static Stream<Arguments> invalidFieldValues() {
        return Stream.of(
                Arguments.of("firstName", " "),
                Arguments.of("companyName", "a".repeat(201)),
                Arguments.of("companyDescription", "a".repeat(501)),
                Arguments.of("website", "acme.example.com"),
                Arguments.of("phoneNumber", "123"),
                Arguments.of("cityId", 1L),
                Arguments.of("version", null));
    }

    @Test
    void allowsOnlyRecruitersAndAnswersNotFoundBeforeProfileExists() throws Exception {
        UUID userId = createProfile();

        mockMvc.perform(get(OWN_PROFILE).with(jwt().jwt(token -> token.subject(userId.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_CANDIDATE"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(OWN_PROFILE).with(recruiter(UUID.randomUUID()))).andExpect(status().isNotFound());
        mockMvc.perform(get(OWN_PROFILE)).andExpect(status().isUnauthorized());
    }

    private UUID createProfile() {
        UUID userId = UUID.randomUUID();
        employerProfileService.createProfile(userId, userId + "@example.com", "Piotr", "Zieliński");
        return userId;
    }

    private ResultActions updateProfile(UUID userId, Map<String, Object> update) throws Exception {
        return mockMvc.perform(put(OWN_PROFILE).with(recruiter(userId))
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(update)));
    }

    private static Map<String, Object> validUpdate(long version) {
        Map<String, Object> update = new HashMap<>();
        update.put("firstName", "Ewa");
        update.put("lastName", "Zielińska");
        update.put("phoneNumber", "+48600100200");
        update.put("companyName", "  Acme Logistyka ");
        update.put("companyDescription", "Magazyny i transport w całej Polsce.");
        update.put("website", "https://acme.example.com");
        update.put("cityId", WROCLAW);
        update.put("version", version);
        return update;
    }

    private String registeredEventPayload(String username) {
        return jdbcTemplate.queryForObject(
                "SELECT payload::text FROM outbox_event WHERE event_type = ? AND payload->>'email' = ?",
                String.class, RecruiterRegisteredEvent.class.getName(), username + "@example.com");
    }

    private int employerCount(UUID userId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM employer WHERE user_id = ?", Integer.class, userId);
    }

    static RequestPostProcessor recruiter(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_RECRUITER"));
    }
}
