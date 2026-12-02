package com.candidate_manager.auth.infrastructure;

import com.candidate_manager.shared.directory.UserAccount;
import com.candidate_manager.shared.directory.UserAccountDirectory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class KeycloakUserAccountDirectory implements UserAccountDirectory {

    private final KeycloakAdminClient keycloakAdminClient;

    @Override
    public Optional<UserAccount> findAccount(UUID userId) {
        return keycloakAdminClient.findUser(userId.toString())
                .filter(user -> user.email() != null)
                .map(user -> new UserAccount(user.email(), user.firstName(), user.emailVerified()));
    }
}
