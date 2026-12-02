package com.candidate_manager.employer.application;

import com.candidate_manager.employer.domain.VerificationStatus;
import com.candidate_manager.shared.integration.RegistryResult;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AdminEmployerViews {

    private AdminEmployerViews() {
    }

    public record VerificationRequestSummary(UUID employerId, String companyName, String nip, String email,
                                             RegistryResult registryResult, String registryName, Instant requestedAt) {
    }

    public record VerificationRequestPage(List<VerificationRequestSummary> items, int page, int size, long totalItems,
                                          int totalPages) {
    }

    public record VerificationRequestDetails(
            UUID employerId,
            String firstName,
            String lastName,
            String email,
            String phoneNumber,
            String companyName,
            String companyDescription,
            String website,
            EmployerCity city,
            String nip,
            VerificationStatus status,
            RegistryResult registryResult,
            String registryName,
            String registryVatStatus,
            String registryAddress,
            Instant registryCheckedAt,
            boolean emailDomainMatchesWebsite,
            List<OtherAccountWithSameNip> otherAccountsWithSameNip,
            String rejectionReason,
            Instant requestedAt,
            Instant decidedAt,
            long version) {
    }

    public record OtherAccountWithSameNip(UUID employerId, String email, String companyName, VerificationStatus status) {
    }
}
