package com.candidate_manager.employer.application;

import com.candidate_manager.employer.domain.Employer;
import com.candidate_manager.employer.domain.EmployerDetails;
import com.candidate_manager.employer.domain.EmployerRepository;
import com.candidate_manager.employer.domain.EmployerVerificationConflictException;
import com.candidate_manager.employer.domain.Nip;
import com.candidate_manager.shared.directory.CatalogDirectory;
import com.candidate_manager.shared.directory.UserAccount;
import com.candidate_manager.shared.directory.UserAccountDirectory;
import com.candidate_manager.shared.integration.CompanyRegistry;
import com.candidate_manager.shared.integration.CompanyRegistryLookup;
import com.candidate_manager.shared.web.InvalidFieldsException;
import com.candidate_manager.shared.web.InvalidFieldsException.FieldError;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmployerProfileService {

    private final EmployerRepository employerRepository;
    private final CatalogDirectory catalogDirectory;
    private final EmployerProfileMapper employerProfileMapper;
    private final CompanyRegistry companyRegistry;
    private final TransactionTemplate transactionTemplate;
    private final UserAccountDirectory userAccountDirectory;

    @Transactional
    public void createProfile(UUID userId, String email, String firstName, String lastName) {
        Employer employer = employerRepository.save(new Employer(userId, email, firstName, lastName, Instant.now()));
        log.info("Created employer profile {} for user {}", employer.getId(), userId);
    }

    @Transactional(readOnly = true)
    public EmployerProfile findProfile(UUID userId) {
        return employerProfileMapper.toProfile(findEmployer(userId));
    }

    @Transactional
    public EmployerProfile updateProfile(UUID userId, EmployerDetails details, long expectedVersion) {
        Employer employer = findEmployerInVersion(userId, expectedVersion);
        List<FieldError> errors = new ArrayList<>();
        if (details.cityId() != null && catalogDirectory.findCity(details.cityId()).isEmpty()) {
            errors.add(new FieldError("cityId", "unknown city"));
        }
        if (details.nip() != null && !Nip.isValid(details.nip())) {
            errors.add(new FieldError("nip", "is not a valid NIP"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidFieldsException(errors);
        }
        employer.updateDetails(details, Instant.now());
        EmployerProfile updatedProfile = employerProfileMapper.toProfile(employerRepository.saveAndFlush(employer));
        log.info("Updated employer profile {} to version {}", updatedProfile.id(), updatedProfile.version());
        return updatedProfile;
    }

    public EmployerProfile requestVerification(UUID userId, long expectedVersion) {
        String nip = transactionTemplate.execute(transaction -> {
            Employer employer = findEmployerInVersion(userId, expectedVersion);
            requireIdentity(employer);
            if (!employer.canRequestVerification()) {
                throw new EmployerVerificationConflictException("The company is already verified or waiting for verification");
            }
            return employer.getNip();
        });
        if (!userAccountDirectory.findAccount(userId).map(UserAccount::emailVerified).orElse(false)) {
            throw new InvalidFieldsException(List.of(new FieldError("email", "confirm the e-mail address before requesting verification")));
        }
        CompanyRegistryLookup lookup = companyRegistry.lookup(nip);
        return transactionTemplate.execute(transaction -> {
            Employer employer = findEmployerInVersion(userId, expectedVersion);
            if (!nip.equals(employer.getNip())) {
                throw new ObjectOptimisticLockingFailureException(Employer.class, employer.getId());
            }
            employer.requestVerification(lookup, Instant.now());
            EmployerProfile profile = employerProfileMapper.toProfile(employerRepository.saveAndFlush(employer));
            log.info("Employer {} requested verification, registry result {}", profile.id(), lookup.result());
            return profile;
        });
    }

    private void requireIdentity(Employer employer) {
        List<FieldError> missing = new ArrayList<>();
        if (employer.getCompanyName() == null) {
            missing.add(new FieldError("companyName", "fill in the company name before requesting verification"));
        }
        if (employer.getNip() == null) {
            missing.add(new FieldError("nip", "fill in the NIP before requesting verification"));
        }
        if (!missing.isEmpty()) {
            throw new InvalidFieldsException(missing);
        }
    }

    private Employer findEmployerInVersion(UUID userId, long expectedVersion) {
        Employer employer = findEmployer(userId);
        if (!employer.hasVersion(expectedVersion)) {
            throw new ObjectOptimisticLockingFailureException(Employer.class, employer.getId());
        }
        return employer;
    }

    private Employer findEmployer(UUID userId) {
        return employerRepository.findByUserId(userId).orElseThrow(EmployerProfileNotFoundException::new);
    }
}
