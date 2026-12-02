package com.candidate_manager.employer.application;

import com.candidate_manager.employer.domain.Employer;
import com.candidate_manager.shared.directory.CatalogCity;
import com.candidate_manager.shared.directory.CatalogDirectory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class EmployerProfileMapper {

    private final CatalogDirectory catalogDirectory;

    EmployerProfile toProfile(Employer employer) {
        return new EmployerProfile(
                employer.getId(),
                employer.getEmail(),
                employer.getFirstName(),
                employer.getLastName(),
                employer.getPhoneNumber(),
                employer.getCompanyName(),
                employer.getCompanyDescription(),
                employer.getWebsite(),
                employer.getCityId() == null ? null : cityOf(employer.getCityId()),
                employer.getNip(),
                employer.isComplete(),
                employer.canPublishHiringRequests(),
                verificationOf(employer),
                employer.getCreatedAt(),
                employer.getUpdatedAt(),
                employer.getVersion());
    }

    EmployerVerification verificationOf(Employer employer) {
        return new EmployerVerification(
                employer.getVerificationStatus(),
                employer.getVerifiedCompanyName(),
                employer.getRejectionReason(),
                employer.getRegistryResult(),
                employer.getRegistryName(),
                employer.getVerificationRequestedAt(),
                employer.getVerificationDecidedAt());
    }

    EmployerCity cityOf(long cityId) {
        CatalogCity city = catalogDirectory.findCity(cityId).orElseThrow();
        return new EmployerCity(city.id(), city.name(), city.municipality(), city.county(), city.voivodeship());
    }
}
