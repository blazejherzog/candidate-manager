package com.candidate_manager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.rabbitmq.host=localhost",
        "spring.rabbitmq.port=1",
        "spring.rabbitmq.username=unused-in-this-test",
        "spring.rabbitmq.password=unused-in-this-test",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=http://localhost:1/realms/cm-realm",
        "keycloak.url=http://localhost:1",
        "keycloak.realm=cm-realm",
        "keycloak.client-secret=unused-in-this-test"
})
@Import(PostgresOnlyTestcontainersConfiguration.class)
class ApplicationStartsWithoutRabbitMqIntegrationTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void startsWhenRabbitMqIsUnavailable() {
        assertThat(applicationContext).isNotNull();
    }
}
