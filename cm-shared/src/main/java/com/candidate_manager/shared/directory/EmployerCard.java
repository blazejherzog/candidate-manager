package com.candidate_manager.shared.directory;

import java.util.UUID;

public record EmployerCard(UUID employerId, UUID recruiterUserId, String companyName, String companyDescription,
                           String website, Long cityId, boolean verified) {

    public boolean canPublishHiringRequests() {
        return verified;
    }
}
