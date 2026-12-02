package com.candidate_manager.employer.application;

import com.candidate_manager.employer.domain.Employer;
import com.candidate_manager.employer.domain.EmployerRepository;
import com.candidate_manager.shared.directory.EmployerCard;
import com.candidate_manager.shared.directory.EmployerDirectory;
import com.candidate_manager.shared.directory.RecruiterContact;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
class EmployerDirectoryService implements EmployerDirectory {

    private final EmployerRepository employerRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<EmployerCard> findEmployerOfRecruiter(UUID recruiterUserId) {
        return employerRepository.findByUserId(recruiterUserId).map(EmployerDirectoryService::toCard);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RecruiterContact> findRecruiterContact(UUID recruiterUserId) {
        return employerRepository.findByUserId(recruiterUserId).map(employer -> new RecruiterContact(
                employer.getFirstName(), employer.getLastName(), employer.getEmail(), employer.getPhoneNumber()));
    }

    private static EmployerCard toCard(Employer employer) {
        return new EmployerCard(
                employer.getId(),
                employer.getUserId(),
                employer.displayedCompanyName(),
                employer.getCompanyDescription(),
                employer.getWebsite(),
                employer.getCityId(),
                employer.canPublishHiringRequests());
    }
}
