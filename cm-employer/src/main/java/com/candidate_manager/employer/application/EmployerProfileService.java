package com.candidate_manager.employer.application;

import com.candidate_manager.employer.domain.Employer;
import com.candidate_manager.employer.domain.EmployerDetails;
import com.candidate_manager.employer.domain.EmployerRepository;
import com.candidate_manager.shared.directory.CatalogCity;
import com.candidate_manager.shared.directory.CatalogDirectory;
import com.candidate_manager.shared.web.InvalidFieldsException;
import com.candidate_manager.shared.web.InvalidFieldsException.FieldError;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmployerProfileService {

    private final EmployerRepository employerRepository;
    private final CatalogDirectory catalogDirectory;

    @Transactional
    public void createProfile(UUID userId, String email, String firstName, String lastName) {
        Employer employer = employerRepository.save(new Employer(userId, email, firstName, lastName, Instant.now()));
        log.info("Created employer profile {} for user {}", employer.getId(), userId);
    }

    @Transactional(readOnly = true)
    public EmployerProfile findProfile(UUID userId) {
        return toProfile(findEmployer(userId));
    }

    @Transactional
    public EmployerProfile updateProfile(UUID userId, EmployerDetails details, long expectedVersion) {
        Employer employer = findEmployer(userId);
        if (!employer.hasVersion(expectedVersion)) {
            throw new ObjectOptimisticLockingFailureException(Employer.class, employer.getId());
        }
        if (details.cityId() != null && catalogDirectory.findCity(details.cityId()).isEmpty()) {
            throw new InvalidFieldsException(List.of(new FieldError("cityId", "unknown city")));
        }
        employer.updateDetails(details, Instant.now());
        EmployerProfile updatedProfile = toProfile(employerRepository.saveAndFlush(employer));
        log.info("Updated employer profile {} to version {}", updatedProfile.id(), updatedProfile.version());
        return updatedProfile;
    }

    private Employer findEmployer(UUID userId) {
        return employerRepository.findByUserId(userId).orElseThrow(EmployerProfileNotFoundException::new);
    }

    private EmployerProfile toProfile(Employer employer) {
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
                employer.canPublishHiringRequests(),
                employer.getCreatedAt(),
                employer.getUpdatedAt(),
                employer.getVersion());
    }

    private EmployerCity cityOf(long cityId) {
        CatalogCity city = catalogDirectory.findCity(cityId).orElseThrow();
        return new EmployerCity(city.id(), city.name(), city.municipality(), city.county(), city.voivodeship());
    }
}
