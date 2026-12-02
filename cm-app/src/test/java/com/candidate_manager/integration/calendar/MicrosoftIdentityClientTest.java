package com.candidate_manager.integration.calendar;

import com.candidate_manager.shared.integration.CalendarReconnectRequiredException;
import com.candidate_manager.shared.integration.CalendarUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import static com.candidate_manager.integration.calendar.MicrosoftGraphClientTest.PROPERTIES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MicrosoftIdentityClientTest {

    private static final String TOKEN_URL = "https://login.example.com/common/oauth2/v2.0/token";

    private MockRestServiceServer server;
    private MicrosoftIdentityClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new MicrosoftIdentityClient(builder, PROPERTIES);
    }

    @Test
    void buildsAuthorizationUrlWithPkceAndOfflineAccess() {
        var parameters = UriComponentsBuilder.fromUri(client.authorizationUrl("state-1", "challenge-1")).build().getQueryParams();

        assertThat(client.authorizationUrl("state-1", "challenge-1").toString())
                .startsWith("https://login.example.com/common/oauth2/v2.0/authorize?");
        assertThat(parameters.getFirst("state")).isEqualTo("state-1");
        assertThat(parameters.getFirst("code_challenge")).isEqualTo("challenge-1");
        assertThat(parameters.getFirst("code_challenge_method")).isEqualTo("S256");
        assertThat(parameters.getFirst("scope")).contains("offline_access").contains("Calendars.ReadWrite");
        assertThat(parameters.getFirst("redirect_uri")).isEqualTo("http://localhost:5173/calendar/callback");
    }

    @Test
    void redeemsCodeWithVerifierAndSecret() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(content().string(containsString("grant_type=authorization_code")))
                .andExpect(content().string(containsString("code_verifier=verifier-1")))
                .andExpect(content().string(containsString("client_secret=client-secret")))
                .andRespond(withSuccess("{\"access_token\": \"access\", \"refresh_token\": \"refresh\"}", MediaType.APPLICATION_JSON));

        assertThat(client.redeemCode("code-1", "verifier-1")).isEqualTo(new MicrosoftIdentityClient.MicrosoftTokens("access", "refresh"));
    }

    @Test
    void rejectsInvalidAuthorizationCode() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\": \"invalid_grant\"}"));

        assertThatThrownBy(() -> client.redeemCode("code-1", "verifier-1")).isInstanceOf(CalendarConnectionFailedException.class);
    }

    @Test
    void asksForReconnectionOnlyWhenRefreshTokenIsRejected() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\": \"invalid_grant\"}"));
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThatThrownBy(() -> client.refresh("refresh")).isInstanceOf(CalendarReconnectRequiredException.class);
        assertThatThrownBy(() -> client.refresh("refresh"))
                .isInstanceOf(CalendarUnavailableException.class)
                .isNotInstanceOf(CalendarReconnectRequiredException.class);
    }
}
