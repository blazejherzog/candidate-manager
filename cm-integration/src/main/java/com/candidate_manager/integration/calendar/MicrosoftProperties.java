package com.candidate_manager.integration.calendar;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties(prefix = "microsoft")
public record MicrosoftProperties(String clientId, String clientSecret, String tenant, String redirectUri,
                                  String tokenEncryptionKey, URI authorityUrl, URI graphUrl,
                                  Duration authorizationTtl) {

    public boolean isConfigured() {
        return isPresent(clientId) && isPresent(clientSecret) && isPresent(tokenEncryptionKey) && isPresent(redirectUri);
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isBlank();
    }

    @Override
    public String toString() {
        return "MicrosoftProperties[clientId=%s, tenant=%s, redirectUri=%s, authorityUrl=%s, graphUrl=%s]"
                .formatted(clientId, tenant, redirectUri, authorityUrl, graphUrl);
    }
}
