package com.candidate_manager.integration.calendar;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class MicrosoftPropertiesTest {

    private static final String CLIENT_ID = "client-id";
    private static final String CLIENT_SECRET = "client-secret";
    private static final String REDIRECT_URI = "https://app.candidate-manager.example/calendar/callback";
    private static final String TOKEN_ENCRYPTION_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    @Test
    void isConfiguredWhenAllRequiredValuesAreSet() {
        assertThat(properties(CLIENT_ID, CLIENT_SECRET, REDIRECT_URI, TOKEN_ENCRYPTION_KEY).isConfigured()).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void isNotConfiguredWithoutClientId(String clientId) {
        assertThat(properties(clientId, CLIENT_SECRET, REDIRECT_URI, TOKEN_ENCRYPTION_KEY).isConfigured()).isFalse();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void isNotConfiguredWithoutClientSecret(String clientSecret) {
        assertThat(properties(CLIENT_ID, clientSecret, REDIRECT_URI, TOKEN_ENCRYPTION_KEY).isConfigured()).isFalse();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void isNotConfiguredWithoutRedirectUri(String redirectUri) {
        assertThat(properties(CLIENT_ID, CLIENT_SECRET, redirectUri, TOKEN_ENCRYPTION_KEY).isConfigured()).isFalse();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void isNotConfiguredWithoutTokenEncryptionKey(String tokenEncryptionKey) {
        assertThat(properties(CLIENT_ID, CLIENT_SECRET, REDIRECT_URI, tokenEncryptionKey).isConfigured()).isFalse();
    }

    private static MicrosoftProperties properties(String clientId, String clientSecret, String redirectUri, String tokenEncryptionKey) {
        return new MicrosoftProperties(clientId, clientSecret, "common", redirectUri, tokenEncryptionKey,
                URI.create("https://login.example.com"), URI.create("https://graph.example.com/v1.0"), Duration.ofMinutes(10));
    }
}
