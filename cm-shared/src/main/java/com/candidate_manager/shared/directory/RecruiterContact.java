package com.candidate_manager.shared.directory;

public record RecruiterContact(String firstName, String lastName, String email, String phoneNumber) {

    @Override
    public String toString() {
        return "RecruiterContact[***]";
    }
}
