package com.candidate_manager.notification;

import com.candidate_manager.shared.directory.UserAccount;
import com.candidate_manager.shared.directory.UserAccountDirectory;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public class ScriptedUserAccountDirectory implements UserAccountDirectory {

    private final Map<UUID, Supplier<Optional<UserAccount>>> accounts = new ConcurrentHashMap<>();

    public void script(UUID userId, Supplier<Optional<UserAccount>> account) {
        accounts.put(userId, account);
    }

    @Override
    public Optional<UserAccount> findAccount(UUID userId) {
        return accounts.getOrDefault(userId, () -> Optional.of(new UserAccount(userId + "@example.com", "Ewa", true))).get();
    }
}
