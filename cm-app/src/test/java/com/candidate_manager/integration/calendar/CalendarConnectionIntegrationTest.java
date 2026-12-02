package com.candidate_manager.integration.calendar;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.shared.integration.CalendarReconnectRequiredException;
import com.candidate_manager.shared.integration.CalendarStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import static com.candidate_manager.integration.calendar.MicrosoftGraphClientTest.PROPERTIES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CalendarConnectionIntegrationTest {

    private static final String TOKEN_URL = "https://login.example.com/common/oauth2/v2.0/token";

    @Autowired
    private CalendarConnectionRepository connectionRepository;

    @Autowired
    private CalendarAuthorizationRepository authorizationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockRestServiceServer server;
    private TokenCipher tokenCipher;
    private CalendarConnectionService connectionService;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(false).build();
        tokenCipher = new TokenCipher(PROPERTIES);
        connectionService = new CalendarConnectionService(PROPERTIES, new MicrosoftIdentityClient(builder, PROPERTIES),
                new MicrosoftGraphClient(builder, PROPERTIES, new ObjectMapper()), connectionRepository,
                authorizationRepository, tokenCipher);
    }

    @Test
    void connectsCalendarWithSingleUseStateAndStoresRefreshTokenEncrypted() throws Exception {
        UUID recruiter = UUID.randomUUID();
        String state = stateOf(connectionService.startAuthorization(recruiter).authorizationUrl().toString());
        String codeVerifier = jdbcTemplate.queryForObject("SELECT code_verifier FROM calendar_authorization WHERE state = ?", String.class, state);
        server.expect(requestTo(TOKEN_URL))
                .andExpect(content().string(containsString("code_verifier=" + codeVerifier)))
                .andRespond(withSuccess("{\"access_token\": \"access-1\", \"refresh_token\": \"refresh-1\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(containsString("/me?"))).andRespond(withSuccess("{\"mail\": \"ewa@firma.pl\"}", MediaType.APPLICATION_JSON));

        CalendarConnectionService.CalendarConnectionView connected = connectionService.connect(recruiter, "code-1", state);

        assertThat(connected).isEqualTo(new CalendarConnectionService.CalendarConnectionView(CalendarStatus.CONNECTED, "ewa@firma.pl"));
        String stored = jdbcTemplate.queryForObject("SELECT encrypted_refresh_token FROM calendar_connection WHERE recruiter_user_id = ?",
                String.class, recruiter);
        assertThat(stored).doesNotContain("refresh-1");
        assertThat(tokenCipher.decrypt(stored)).isEqualTo("refresh-1");
        assertThatThrownBy(() -> connectionService.connect(recruiter, "code-1", state)).isInstanceOf(CalendarConnectionFailedException.class);
        server.verify();
    }

    @Test
    void sendsCodeChallengeDerivedFromStoredVerifier() throws Exception {
        UUID recruiter = UUID.randomUUID();
        String url = connectionService.startAuthorization(recruiter).authorizationUrl().toString();
        String codeVerifier = jdbcTemplate.queryForObject("SELECT code_verifier FROM calendar_authorization WHERE state = ?",
                String.class, stateOf(url));

        assertThat(challengeIn(url)).isEqualTo(codeChallengeOf(codeVerifier));
    }

    @Test
    void rejectsStateOfAnotherRecruiterAndExpiredState() {
        UUID recruiter = UUID.randomUUID();
        String state = stateOf(connectionService.startAuthorization(recruiter).authorizationUrl().toString());

        assertThatThrownBy(() -> connectionService.connect(UUID.randomUUID(), "code-1", state)).isInstanceOf(CalendarConnectionFailedException.class);

        authorizationRepository.save("expired-state", recruiter, "verifier", Instant.now().minus(Duration.ofMinutes(1)));
        assertThatThrownBy(() -> connectionService.connect(recruiter, "code-1", "expired-state")).isInstanceOf(CalendarConnectionFailedException.class);
        server.verify();
    }

    @Test
    void storesRotatedRefreshTokenAndAsksForReconnectionWhenMicrosoftRejectsIt() {
        UUID recruiter = UUID.randomUUID();
        connectionRepository.saveConnected(recruiter, "ewa@firma.pl", tokenCipher.encrypt("refresh-1"), Instant.now());
        server.expect(requestTo(TOKEN_URL))
                .andExpect(content().string(containsString("refresh_token=refresh-1")))
                .andRespond(withSuccess("{\"access_token\": \"access-2\", \"refresh_token\": \"refresh-2\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(TOKEN_URL))
                .andExpect(content().string(containsString("refresh_token=refresh-2")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body("{\"error\": \"invalid_grant\"}"));

        assertThat(connectionService.accessTokenFor(recruiter)).isEqualTo("access-2");
        assertThatThrownBy(() -> connectionService.accessTokenFor(recruiter)).isInstanceOf(CalendarReconnectRequiredException.class);

        assertThat(connectionService.status(recruiter).status()).isEqualTo(CalendarStatus.RECONNECT_REQUIRED);
        assertThatThrownBy(() -> connectionService.accessTokenFor(recruiter)).isInstanceOf(CalendarReconnectRequiredException.class);
        server.verify();
    }

    private static String stateOf(String url) {
        return UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst("state");
    }

    private static String challengeIn(String url) {
        return UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst("code_challenge");
    }

    private static String codeChallengeOf(String codeVerifier) throws Exception {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(codeVerifier.getBytes(StandardCharsets.US_ASCII)));
    }
}
