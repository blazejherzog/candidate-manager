package com.candidate_manager.employer;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.employer.application.AdminEmployerService;
import com.candidate_manager.employer.application.EmployerProfileService;
import com.candidate_manager.employer.domain.EmployerVerificationConflictException;
import com.candidate_manager.matching.MatchingTestData;
import com.candidate_manager.notification.ScriptedUserAccountDirectory;
import com.candidate_manager.shared.directory.UserAccount;
import com.candidate_manager.shared.directory.EmployerDirectory;
import com.candidate_manager.shared.integration.CompanyRegistryLookup;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.candidate_manager.employer.EmployerTestData.randomNip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EmployerVerificationIntegrationTest {

    private static final String OWN_PROFILE = "/api/employers/me";
    private static final String ADMIN_EMPLOYERS = "/api/admin/employers";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EmployerProfileService employerProfileService;

    @Autowired
    private AdminEmployerService adminEmployerService;

    @Autowired
    private EmployerDirectory employerDirectory;

    @Autowired
    private ScriptedCompanyRegistry companyRegistry;

    @Autowired
    private MatchingTestData data;

    @Autowired
    private ScriptedUserAccountDirectory accounts;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void letsRecruiterPublishOnlyAfterAdministratorApprovesVerifiedCompany() throws Exception {
        UUID recruiter = newRecruiter();
        JsonNode profile = json(updateProfile(recruiter, details("Acme Logistyka", null, 0)).andExpect(status().isOk()));
        requestVerification(recruiter, profile.path("version").asLong()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("nip"));
        updateProfile(recruiter, details("Acme Logistyka", "1234567890", profile.path("version").asLong()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("nip"));
        String nip = randomNip();
        profile = json(updateProfile(recruiter, details("Acme Logistyka", nip.substring(0, 3) + "-" + nip.substring(3), profile.path("version").asLong()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nip").value(nip))
                .andExpect(jsonPath("$.verification.status").value("UNVERIFIED"))
                .andExpect(jsonPath("$.canPublishHiringRequests").value(false)));
        assertPublishingBlockedBy(recruiter, "employerVerification");

        profile = json(requestVerification(recruiter, profile.path("version").asLong())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verification.status").value("PENDING"))
                .andExpect(jsonPath("$.verification.registryResult").value("FOUND"))
                .andExpect(jsonPath("$.verification.registryName").value("FIRMA TESTOWA SP. Z O.O.")));
        requestVerification(recruiter, profile.path("version").asLong()).andExpect(status().isConflict());
        assertPublishingBlockedBy(recruiter, "employerVerification");
        UUID employerId = UUID.fromString(profile.path("id").asText());
        mockMvc.perform(get(ADMIN_EMPLOYERS).param("size", "50").with(administrator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].employerId", hasItem(employerId.toString())));
        JsonNode request = json(mockMvc.perform(get(ADMIN_EMPLOYERS + "/" + employerId).with(administrator()))
                .andExpect(jsonPath("$.registryAddress").value("UL. TESTOWA 1, 00-001 WARSZAWA"))
                .andExpect(jsonPath("$.emailDomainMatchesWebsite").value(false)));

        decide(employerId, "approve", Map.of("version", request.path("version").asLong()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VERIFIED"));

        awaitNotification(recruiter, "EMPLOYER_VERIFIED");
        mockMvc.perform(get(OWN_PROFILE).with(recruiter(recruiter)))
                .andExpect(jsonPath("$.verification.status").value("VERIFIED"))
                .andExpect(jsonPath("$.verification.verifiedCompanyName").value("Acme Logistyka"))
                .andExpect(jsonPath("$.canPublishHiringRequests").value(true));
        assertThat(employerDirectory.findEmployerOfRecruiter(recruiter).orElseThrow().canPublishHiringRequests()).isTrue();
    }

    @Test
    void rejectsWithReasonAndAcceptsCorrectedRequest() throws Exception {
        UUID recruiter = newRecruiter();
        companyRegistryAnswersFor(recruiter, CompanyRegistryLookup.notFound());
        JsonNode pending = json(requestVerification(recruiter, json(updateProfile(recruiter, details("Krzak", nipOf(recruiter), 0))).path("version").asLong())
                .andExpect(jsonPath("$.verification.registryResult").value("NOT_FOUND")));
        UUID employerId = UUID.fromString(pending.path("id").asText());
        long version = adminVersionOf(employerId);

        decide(employerId, "reject", Map.of("reason", "  ", "version", version)).andExpect(status().isBadRequest());
        decide(employerId, "approve", Map.of("version", version - 1)).andExpect(status().isConflict());
        assertThat(jdbcTemplate.queryForObject("SELECT verification_status FROM employer WHERE id = ?", String.class, employerId))
                .isEqualTo("PENDING");
        decide(employerId, "reject", Map.of("reason", "NIP nie występuje w rejestrze", "version", version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        decide(employerId, "approve", Map.of("version", version + 1)).andExpect(status().isConflict());

        awaitNotification(recruiter, "EMPLOYER_REJECTED");
        JsonNode rejected = json(mockMvc.perform(get(OWN_PROFILE).with(recruiter(recruiter)))
                .andExpect(jsonPath("$.verification.rejectionReason").value("NIP nie występuje w rejestrze")));
        String correctedNip = randomNip();
        JsonNode corrected = json(updateProfile(recruiter, details("Krzak", correctedNip, rejected.path("version").asLong())));
        requestVerification(recruiter, corrected.path("version").asLong())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verification.status").value("PENDING"))
                .andExpect(jsonPath("$.verification.rejectionReason").doesNotExist());
    }

    @Test
    void requiresNewVerificationAfterNameChangeButKeepsShowingApprovedName() throws Exception {
        UUID recruiter = data.recruiter();
        JsonNode profile = json(mockMvc.perform(get(OWN_PROFILE).with(recruiter(recruiter))));

        updateProfile(recruiter, details("Google", profile.path("nip").asText(), profile.path("version").asLong()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verification.status").value("UNVERIFIED"))
                .andExpect(jsonPath("$.verification.verifiedCompanyName").value("Acme"))
                .andExpect(jsonPath("$.canPublishHiringRequests").value(false));

        assertThat(employerDirectory.findEmployerOfRecruiter(recruiter).orElseThrow().companyName()).isEqualTo("Acme");
        assertPublishingBlockedBy(recruiter, "employerVerification");
    }

    @Test
    void showsOtherAccountsWithTheSameNipToAdministrator() throws Exception {
        UUID first = newRecruiter();
        UUID second = newRecruiter();
        String nip = randomNip();
        json(updateProfile(first, details("Acme", nip, 0)));
        JsonNode pending = json(requestVerification(second, json(updateProfile(second, details("Acme Kraków", nip, 0))).path("version").asLong()));

        mockMvc.perform(get(ADMIN_EMPLOYERS + "/" + pending.path("id").asText()).with(administrator()))
                .andExpect(jsonPath("$.otherAccountsWithSameNip[0].email").value(first + "@example.com"))
                .andExpect(jsonPath("$.otherAccountsWithSameNip[0].status").value("UNVERIFIED"));
    }

    @Test
    void recordsUnavailableRegistryAndLeavesDecisionToAdministrator() throws Exception {
        UUID recruiter = newRecruiter();
        companyRegistryAnswersFor(recruiter, CompanyRegistryLookup.unavailable());

        requestVerification(recruiter, json(updateProfile(recruiter, details("Acme", nipOf(recruiter), 0))).path("version").asLong())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verification.status").value("PENDING"))
                .andExpect(jsonPath("$.verification.registryResult").value("UNAVAILABLE"));
    }

    @Test
    void requiresConfirmedEmailBeforeRequestingVerification() throws Exception {
        UUID recruiter = newRecruiter();
        accounts.script(recruiter, () -> Optional.of(new UserAccount(recruiter + "@example.com", "Ewa", false)));
        JsonNode profile = json(updateProfile(recruiter, details("Acme", randomNip(), 0)));

        requestVerification(recruiter, profile.path("version").asLong())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("email"));
    }

    @Test
    void keepsAdministrationToAdministrators() throws Exception {
        UUID recruiter = newRecruiter();
        UUID employerId = UUID.fromString(json(updateProfile(recruiter, details("Acme", randomNip(), 0))).path("id").asText());

        mockMvc.perform(get(ADMIN_EMPLOYERS).with(recruiter(recruiter))).andExpect(status().isForbidden());
        mockMvc.perform(post(ADMIN_EMPLOYERS + "/" + employerId + "/approve").with(recruiter(recruiter))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\": 1}")).andExpect(status().isForbidden());
        mockMvc.perform(get(ADMIN_EMPLOYERS + "/" + UUID.randomUUID()).with(administrator())).andExpect(status().isNotFound());
        decide(employerId, "approve", Map.of("version", 1)).andExpect(status().isConflict());
    }

    @Test
    void letsOnlyOneOfConcurrentDecisionsWin() throws Exception {
        UUID recruiter = newRecruiter();
        JsonNode pending = json(requestVerification(recruiter, json(updateProfile(recruiter, details("Acme", randomNip(), 0))).path("version").asLong()));
        UUID employerId = UUID.fromString(pending.path("id").asText());
        long version = adminVersionOf(employerId);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> decisions = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            decisions.add(executor.submit(() -> {
                start.await();
                return attempt(() -> adminEmployerService.approve(UUID.randomUUID(), employerId, version));
            }));
            decisions.add(executor.submit(() -> {
                start.await();
                return attempt(() -> adminEmployerService.reject(UUID.randomUUID(), employerId, "Brak danych", version));
            }));
            start.countDown();
        }

        int successful = 0;
        for (Future<Boolean> decision : decisions) {
            successful += decision.get() ? 1 : 0;
        }
        assertThat(successful).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT verification_status FROM employer WHERE id = ?", String.class, employerId))
                .isIn("VERIFIED", "REJECTED");
    }

    private static boolean attempt(Runnable decision) {
        try {
            decision.run();
            return true;
        } catch (ObjectOptimisticLockingFailureException | EmployerVerificationConflictException lost) {
            return false;
        }
    }

    private void assertPublishingBlockedBy(UUID recruiter, String field) throws Exception {
        JsonNode draft = json(mockMvc.perform(post("/api/hiring-requests").with(recruiter(recruiter))
                .contentType(MediaType.APPLICATION_JSON).content("{\"positionName\": \"Magazynier\"}")).andExpect(status().isCreated()));
        mockMvc.perform(post("/api/hiring-requests/" + draft.path("id").asText() + "/publish").with(recruiter(recruiter))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\": " + draft.path("version").asLong() + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem(field)));
    }

    private final Map<UUID, String> scriptedNips = new HashMap<>();

    private void companyRegistryAnswersFor(UUID recruiter, CompanyRegistryLookup lookup) {
        String nip = randomNip();
        scriptedNips.put(recruiter, nip);
        companyRegistry.script(nip, lookup);
    }

    private String nipOf(UUID recruiter) {
        return scriptedNips.get(recruiter);
    }

    private long adminVersionOf(UUID employerId) throws Exception {
        return json(mockMvc.perform(get(ADMIN_EMPLOYERS + "/" + employerId).with(administrator()))).path("version").asLong();
    }

    private UUID newRecruiter() {
        UUID userId = UUID.randomUUID();
        employerProfileService.createProfile(userId, userId + "@example.com", "Ewa", "Zielińska");
        return userId;
    }

    private ResultActions updateProfile(UUID recruiter, Map<String, Object> details) throws Exception {
        return mockMvc.perform(put(OWN_PROFILE).with(recruiter(recruiter))
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(details)));
    }

    private ResultActions requestVerification(UUID recruiter, long version) throws Exception {
        return mockMvc.perform(post(OWN_PROFILE + "/verification").with(recruiter(recruiter))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\": " + version + "}"));
    }

    private ResultActions decide(UUID employerId, String decision, Map<String, Object> body) throws Exception {
        return mockMvc.perform(post(ADMIN_EMPLOYERS + "/" + employerId + "/" + decision).with(administrator())
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    private static Map<String, Object> details(String companyName, String nip, long version) {
        Map<String, Object> details = new HashMap<>();
        details.put("firstName", "Ewa");
        details.put("lastName", "Zielińska");
        details.put("companyName", companyName);
        details.put("nip", nip);
        details.put("version", version);
        return details;
    }

    private void awaitNotification(UUID userId, String type) {
        data.relayAndAwait(() -> jdbcTemplate.queryForList("SELECT type FROM notification WHERE recipient_user_id = ?",
                String.class, userId).contains(type));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static RequestPostProcessor recruiter(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString())).authorities(new SimpleGrantedAuthority("ROLE_RECRUITER"));
    }

    private static RequestPostProcessor administrator() {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString())).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
}
