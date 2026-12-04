package com.candidate_manager.security;

import com.candidate_manager.shared.config.keycloak.KeycloakProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Component
@ConditionalOnProperty(name = "app.local-settings-guard.enabled", havingValue = "true", matchIfMissing = true)
public class LocalSettingsGuard {

    static final String LOCAL_PROFILE = "local";
    static final String LOCAL_CLIENT_SECRET = "cm-backend-local-dev-secret";
    private static final String ANY_ORIGIN = "*";
    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "[::1]", "::1", "0.0.0.0");
    private static final Pattern LOOPBACK_IPV4_ADDRESS = Pattern.compile("127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}");

    public LocalSettingsGuard(Environment environment, KeycloakProperties keycloakProperties, CorsProperties corsProperties) {
        if (!environment.acceptsProfiles(Profiles.of(LOCAL_PROFILE))) {
            rejectLocalSettings(keycloakProperties.getClientSecret(), corsProperties.allowedOrigins());
        }
    }

    private static void rejectLocalSettings(String clientSecret, List<String> allowedOrigins) {
        if (LOCAL_CLIENT_SECRET.equals(clientSecret)) {
            throw new IllegalStateException("keycloak.client-secret is the local development secret outside the local profile. "
                    + "Set KEYCLOAK_CLIENT_SECRET to the cm-backend client secret of the production realm.");
        }
        allowedOrigins.stream()
                .filter(origin -> ANY_ORIGIN.equals(origin.trim()) || isLocalOrigin(origin))
                .findFirst()
                .ifPresent(origin -> {
                    throw new IllegalStateException(("app.cors.allowed-origins contains the local or wildcard origin %s outside the local "
                            + "profile. Allow only the public origins of the frontend, or none for a same-origin deployment.").formatted(origin));
                });
    }

    private static boolean isLocalOrigin(String origin) {
        String host = hostOf(origin);
        return host != null && (LOCAL_HOSTS.contains(host) || LOOPBACK_IPV4_ADDRESS.matcher(host).matches());
    }

    private static String hostOf(String origin) {
        try {
            String host = URI.create(origin.trim()).getHost();
            return host == null ? null : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException invalidOrigin) {
            return null;
        }
    }
}
