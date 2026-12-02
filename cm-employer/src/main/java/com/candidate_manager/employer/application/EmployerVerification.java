package com.candidate_manager.employer.application;

import com.candidate_manager.employer.domain.VerificationStatus;
import com.candidate_manager.shared.integration.RegistryResult;

import java.time.Instant;

public record EmployerVerification(
        VerificationStatus status,
        String verifiedCompanyName,
        String rejectionReason,
        RegistryResult registryResult,
        String registryName,
        Instant requestedAt,
        Instant decidedAt) {
}
