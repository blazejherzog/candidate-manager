package com.candidate_manager.auth;

import com.candidate_manager.KeycloakTestContainer;
import com.candidate_manager.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.UUID;

import static com.candidate_manager.auth.UniqueClientAddress.fromUniqueClientAddress;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RealmUserPolicyIntegrationTest {

    private static final String PASSWORD = "Secret-pass-1";
    private static final int FAILED_LOGINS_BEFORE_LOCKOUT = 5;
    private static final String FRONTEND_CALLBACK = "http://localhost:5173/callback";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private KeycloakTestContainer keycloak;

    @Test
    void userCanSaveUnchangedAccountInAccountConsole() throws Exception {
        String username = registerCandidate();

        assertThat(keycloak.updateOwnAccount(tokenOf(username), account(username, emailOf(username), "Jan", "Kowalski"))
                .is2xxSuccessful()).isTrue();
    }

    @Test
    void userCannotChangeOwnFirstNameInAccountConsole() throws Exception {
        String username = registerCandidate();

        keycloak.updateOwnAccount(tokenOf(username), account(username, emailOf(username), "Janusz", "Kowalski"));

        assertThat(keycloak.userRepresentationOf(username).get("firstName")).isEqualTo("Jan");
    }

    @Test
    void userCannotChangeOwnLastNameInAccountConsole() throws Exception {
        String username = registerCandidate();

        keycloak.updateOwnAccount(tokenOf(username), account(username, emailOf(username), "Jan", "Nowak"));

        assertThat(keycloak.userRepresentationOf(username).get("lastName")).isEqualTo("Kowalski");
    }

    @Test
    void userCannotChangeOwnEmailInAccountConsole() throws Exception {
        String username = registerCandidate();

        keycloak.updateOwnAccount(tokenOf(username), account(username, "changed-" + emailOf(username), "Jan", "Kowalski"));

        assertThat(keycloak.userRepresentationOf(username).get("email")).isEqualTo(emailOf(username));
    }

    @Test
    void locksUserOutAfterRepeatedFailedLogins() throws Exception {
        String username = registerCandidate();

        for (int attempt = 0; attempt < FAILED_LOGINS_BEFORE_LOCKOUT; attempt++) {
            assertThat(keycloak.passwordLoginStatus(username, "Wrong-pass-" + attempt).is4xxClientError()).isTrue();
        }

        assertThat(keycloak.passwordLoginStatus(username, PASSWORD).is4xxClientError()).isTrue();
    }

    @Test
    void startsBrowserLoginForFrontendWithPkce() {
        assertThat(keycloak.startBrowserLogin(FRONTEND_CALLBACK, true).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void rejectsBrowserLoginRedirectingOutsideFrontend() {
        assertThat(keycloak.startBrowserLogin("http://localhost:3000/callback", true).getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void requiresPkceForBrowserLogin() {
        ResponseEntity<Void> response = keycloak.startBrowserLogin(FRONTEND_CALLBACK, false);

        assertThat(response.getStatusCode().is3xxRedirection()).isTrue();
        assertThat(response.getHeaders().getLocation()).asString()
                .startsWith(FRONTEND_CALLBACK)
                .contains("error=invalid_request");
    }

    @Test
    void acceptsRefreshTokenOnlyOnce() throws Exception {
        String username = registerCandidate();
        String firstRefreshToken = keycloak.refreshTokenOf(username, PASSWORD);

        assertThat(keycloak.refresh(firstRefreshToken).getStatusCode().value()).isEqualTo(200);
        assertThat(keycloak.refresh(firstRefreshToken).getStatusCode().value()).isEqualTo(400);
    }

    private String registerCandidate() throws Exception {
        String username = "user" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        mockMvc.perform(post("/api/auth/register/candidate").with(fromUniqueClientAddress()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"username": "%s", "email": "%s", "password": "%s", "firstName": "Jan", "lastName": "Kowalski"}
                        """.formatted(username, emailOf(username), PASSWORD)))
                .andExpect(status().isCreated());
        return username;
    }

    private String tokenOf(String username) {
        return keycloak.loginThroughWebClient(username, PASSWORD);
    }

    private static Map<String, Object> account(String username, String email, String firstName, String lastName) {
        return Map.of("username", username, "email", email, "firstName", firstName, "lastName", lastName);
    }

    private static String emailOf(String username) {
        return username + "@example.com";
    }
}
