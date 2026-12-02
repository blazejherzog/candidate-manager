package com.candidate_manager.integration.calendar;

import com.candidate_manager.shared.integration.CalendarReconnectRequiredException;
import com.candidate_manager.shared.integration.CalendarUnavailableException;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

@Component
class MicrosoftIdentityClient {

    static final String SCOPES = "offline_access openid email User.Read Calendars.ReadWrite MailboxSettings.Read";
    private static final String INVALID_GRANT = "invalid_grant";

    private final RestClient restClient;
    private final MicrosoftProperties properties;

    MicrosoftIdentityClient(RestClient.Builder restClientBuilder, MicrosoftProperties properties) {
        this.restClient = restClientBuilder.build();
        this.properties = properties;
    }

    URI authorizationUrl(String state, String codeChallenge) {
        return UriComponentsBuilder.fromUri(properties.authorityUrl())
                .pathSegment(properties.tenant(), "oauth2", "v2.0", "authorize")
                .queryParam("client_id", properties.clientId())
                .queryParam("response_type", "code")
                .queryParam("redirect_uri", properties.redirectUri())
                .queryParam("response_mode", "query")
                .queryParam("scope", SCOPES)
                .queryParam("state", state)
                .queryParam("code_challenge", codeChallenge)
                .queryParam("code_challenge_method", "S256")
                .queryParam("prompt", "select_account")
                .encode()
                .build()
                .toUri();
    }

    MicrosoftTokens redeemCode(String code, String codeVerifier) {
        MultiValueMap<String, String> form = baseForm();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", properties.redirectUri());
        form.add("code_verifier", codeVerifier);
        try {
            return requestTokens(form);
        } catch (HttpClientErrorException.BadRequest rejected) {
            throw new CalendarConnectionFailedException();
        } catch (RestClientException failure) {
            throw new CalendarUnavailableException("Microsoft did not redeem the authorization code", failure);
        }
    }

    MicrosoftTokens refresh(String refreshToken) {
        MultiValueMap<String, String> form = baseForm();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        try {
            return requestTokens(form);
        } catch (HttpClientErrorException.BadRequest | HttpClientErrorException.Unauthorized rejected) {
            if (rejected.getResponseBodyAsString().contains(INVALID_GRANT)) {
                throw new CalendarReconnectRequiredException("Microsoft no longer accepts the refresh token");
            }
            throw new CalendarUnavailableException("Microsoft rejected the token refresh", rejected);
        } catch (RestClientException failure) {
            throw new CalendarUnavailableException("Microsoft did not refresh the access token", failure);
        }
    }

    private MicrosoftTokens requestTokens(MultiValueMap<String, String> form) {
        TokenResponse response = restClient.post()
                .uri(tokenUrl())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(TokenResponse.class);
        if (response == null || response.accessToken() == null) {
            throw new CalendarUnavailableException("Microsoft returned no access token");
        }
        return new MicrosoftTokens(response.accessToken(), response.refreshToken());
    }

    private MultiValueMap<String, String> baseForm() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", properties.clientId());
        form.add("client_secret", properties.clientSecret());
        form.add("scope", SCOPES);
        return form;
    }

    private URI tokenUrl() {
        return UriComponentsBuilder.fromUri(properties.authorityUrl())
                .pathSegment(properties.tenant(), "oauth2", "v2.0", "token")
                .build()
                .toUri();
    }

    record MicrosoftTokens(String accessToken, String refreshToken) {

        @Override
        public String toString() {
            return "MicrosoftTokens[hidden]";
        }
    }

    private record TokenResponse(@JsonProperty("access_token") String accessToken,
                                 @JsonProperty("refresh_token") String refreshToken) {
    }
}
