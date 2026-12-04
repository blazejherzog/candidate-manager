package com.candidate_manager.security;

import com.candidate_manager.shared.config.keycloak.KeycloakProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

class LocalSettingsGuardTest {

    private static final String PRODUCTION_SECRET = "production-secret";
    private static final String PRODUCTION_ORIGIN = "https://app.candidate-manager.example";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(GuardConfiguration.class)
            .withPropertyValues("keycloak.url=https://auth.candidate-manager.example", "keycloak.realm=cm-realm",
                    "keycloak.client-id=cm-backend");

    @Test
    void startsWithProductionSettings() {
        contextRunner.withPropertyValues("keycloak.client-secret=" + PRODUCTION_SECRET, "app.cors.allowed-origins=" + PRODUCTION_ORIGIN)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(LocalSettingsGuard.class));
    }

    @Test
    void rejectsLocalClientSecretOutsideLocalProfile() {
        contextRunner.withPropertyValues("keycloak.client-secret=" + LocalSettingsGuard.LOCAL_CLIENT_SECRET)
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining("keycloak.client-secret")
                        .hasMessageContaining("KEYCLOAK_CLIENT_SECRET"));
    }

    @Test
    void rejectsLocalhostOriginOutsideLocalProfile() {
        contextRunner.withPropertyValues("keycloak.client-secret=" + PRODUCTION_SECRET,
                        "app.cors.allowed-origins=" + PRODUCTION_ORIGIN + ",http://localhost:5173")
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining("app.cors.allowed-origins")
                        .hasMessageContaining("http://localhost:5173"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://localhost", "HTTP://LOCALHOST:5173", "https://localhost", "http://[::1]:5173",
            "http://127.0.0.1:5173", "http://127.0.0.2", "http://0.0.0.0:5173", "*"})
    void rejectsLocalOrWildcardOriginOutsideLocalProfile(String origin) {
        contextRunner.withPropertyValues("keycloak.client-secret=" + PRODUCTION_SECRET, "app.cors.allowed-origins=" + origin)
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining("app.cors.allowed-origins")
                        .hasMessageContaining(origin));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://localhost.example.com", "http://localhost.candidate-manager.example", "https://127.example.com",
            "not a valid origin"})
    void acceptsNonLocalOrigin(String origin) {
        contextRunner.withPropertyValues("keycloak.client-secret=" + PRODUCTION_SECRET, "app.cors.allowed-origins=" + origin)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void allowsLocalSettingsInLocalProfile() {
        contextRunner.withPropertyValues("spring.profiles.active=local",
                        "keycloak.client-secret=" + LocalSettingsGuard.LOCAL_CLIENT_SECRET, "app.cors.allowed-origins=http://localhost:5173")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(CorsProperties.class)
    @Import({KeycloakProperties.class, LocalSettingsGuard.class})
    static class GuardConfiguration {
    }
}
