package com.candidate_manager.employer.application;

import java.time.Instant;
import java.util.UUID;

public record EmployerProfile(
        UUID id,
        String email,
        String firstName,
        String lastName,
        String phoneNumber,
        String companyName,
        String companyDescription,
        String website,
        EmployerCity city,
        String nip,
        boolean complete,
        boolean canPublishHiringRequests,
        EmployerVerification verification,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    @Override
    public String toString() {
        return "EmployerProfile[id=%s, version=%d]".formatted(id, version);
    }
}
