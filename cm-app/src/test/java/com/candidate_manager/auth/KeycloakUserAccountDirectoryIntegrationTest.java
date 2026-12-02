package com.candidate_manager.auth;

import com.candidate_manager.KeycloakTestContainer;
import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.auth.infrastructure.KeycloakUserAccountDirectory;
import com.candidate_manager.shared.directory.UserAccount;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class KeycloakUserAccountDirectoryIntegrationTest {

    @Autowired
    private KeycloakUserAccountDirectory directory;

    @Autowired
    private KeycloakTestContainer keycloak;

    @Test
    void readsAddressAndWhetherTheUserConfirmedIt() {
        String username = "account-" + UUID.randomUUID().toString().substring(0, 8);
        keycloak.createUserWithRegistrationId(username, UUID.randomUUID());
        UUID userId = keycloak.userIdOf(username);

        assertThat(directory.findAccount(userId)).contains(new UserAccount(username + "@example.com", "Jan", false));

        keycloak.confirmEmail(username);
        assertThat(directory.findAccount(userId)).contains(new UserAccount(username + "@example.com", "Jan", true));
        assertThat(directory.findAccount(UUID.randomUUID())).isEmpty();
    }
}
