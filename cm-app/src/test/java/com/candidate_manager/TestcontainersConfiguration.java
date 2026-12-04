package com.candidate_manager;

import com.candidate_manager.matching.MatchingTestData;
import com.candidate_manager.employer.EmployerTestData;
import com.candidate_manager.employer.ScriptedCompanyRegistry;
import com.candidate_manager.meeting.ScriptedRecruiterCalendar;
import com.candidate_manager.normalization.ScriptedSkillNormalizer;
import com.candidate_manager.notification.MailpitContainer;
import com.candidate_manager.notification.ScriptedUserAccountDirectory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
@Import({MatchingTestData.class, EmployerTestData.class})
public class TestcontainersConfiguration {

    @Bean
    @Primary
    ScriptedSkillNormalizer scriptedSkillNormalizer() {
        return new ScriptedSkillNormalizer();
    }

    @Bean
    @Primary
    ScriptedUserAccountDirectory scriptedUserAccountDirectory() {
        return new ScriptedUserAccountDirectory();
    }

    @Bean
    MailpitContainer mailpitContainer() {
        return new MailpitContainer();
    }

    @Bean
    DynamicPropertyRegistrar mailpitContainerProperties(MailpitContainer mailpit) {
        return registry -> {
            registry.add("spring.mail.host", mailpit::getHost);
            registry.add("spring.mail.port", mailpit::smtpPort);
        };
    }

    @Bean
    @Primary
    ScriptedCompanyRegistry scriptedCompanyRegistry() {
        return new ScriptedCompanyRegistry();
    }

    @Bean
    @Primary
    ScriptedRecruiterCalendar scriptedRecruiterCalendar() {
        return new ScriptedRecruiterCalendar();
    }

    @Bean
    @ServiceConnection
    PostgreSQLContainer<?> postgresContainer() {
        return new PostgreSQLContainer<>(DockerImageName.parse("postgres:15"));
    }

    @Bean
    @ServiceConnection
    RabbitMQContainer rabbitContainer() {
        return new RabbitMQContainer(DockerImageName.parse("rabbitmq:3-management"));
    }

    @Bean
    KeycloakTestContainer keycloakContainer() {
        return new KeycloakTestContainer();
    }

    @Bean
    DynamicPropertyRegistrar keycloakContainerProperties(KeycloakTestContainer keycloak) {
        return registry -> {
            registry.add("keycloak.url", keycloak::url);
            registry.add("keycloak.realm", () -> KeycloakTestContainer.REALM);
            registry.add("keycloak.client-secret", keycloak::readGeneratedBackendClientSecret);
            registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", keycloak::issuerUri);
        };
    }
}
