package com.candidate_manager.shared.directory;

public record UserAccount(String email, String firstName, boolean emailVerified) {

    @Override
    public String toString() {
        return "UserAccount[emailVerified=%s]".formatted(emailVerified);
    }
}
