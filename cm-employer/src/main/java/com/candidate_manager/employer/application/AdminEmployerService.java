package com.candidate_manager.employer.application;

import com.candidate_manager.employer.application.AdminEmployerViews.OtherAccountWithSameNip;
import com.candidate_manager.employer.application.AdminEmployerViews.VerificationRequestDetails;
import com.candidate_manager.employer.application.AdminEmployerViews.VerificationRequestPage;
import com.candidate_manager.employer.application.AdminEmployerViews.VerificationRequestSummary;
import com.candidate_manager.employer.domain.Employer;
import com.candidate_manager.employer.domain.EmployerRepository;
import com.candidate_manager.employer.domain.VerificationStatus;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.event.EmployerVerificationDecidedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminEmployerService {

    private static final Sort OLDEST_REQUEST_FIRST = Sort.by(Sort.Order.asc("verificationRequestedAt"), Sort.Order.asc("id"));
    private static final String WWW_PREFIX = "www.";

    private final EmployerRepository employerRepository;
    private final EmployerProfileMapper employerProfileMapper;
    private final EventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public VerificationRequestPage list(VerificationStatus status, int page, int size) {
        Page<Employer> employers = employerRepository.findByVerificationStatus(status, PageRequest.of(page, size, OLDEST_REQUEST_FIRST));
        return new VerificationRequestPage(employers.getContent().stream().map(AdminEmployerService::toSummary).toList(),
                page, size, employers.getTotalElements(), employers.getTotalPages());
    }

    @Transactional(readOnly = true)
    public VerificationRequestDetails find(UUID employerId) {
        return toDetails(findEmployer(employerId));
    }

    @Transactional
    public VerificationRequestDetails approve(UUID administratorUserId, UUID employerId, long expectedVersion) {
        Employer employer = findEmployerInVersion(employerId, expectedVersion);
        employer.approve(administratorUserId, Instant.now());
        return decided(employer, true);
    }

    @Transactional
    public VerificationRequestDetails reject(UUID administratorUserId, UUID employerId, String reason, long expectedVersion) {
        Employer employer = findEmployerInVersion(employerId, expectedVersion);
        employer.reject(administratorUserId, reason, Instant.now());
        return decided(employer, false);
    }

    private VerificationRequestDetails decided(Employer employer, boolean approved) {
        Employer saved = employerRepository.saveAndFlush(employer);
        eventPublisher.publish(new EmployerVerificationDecidedEvent(UUID.randomUUID(), Instant.now(), saved.getId(),
                saved.getUserId(), saved.displayedCompanyName(), approved));
        log.info("Verification of employer {} decided: {}", saved.getId(), saved.getVerificationStatus());
        return toDetails(saved);
    }

    private Employer findEmployerInVersion(UUID employerId, long expectedVersion) {
        Employer employer = findEmployer(employerId);
        if (!employer.hasVersion(expectedVersion)) {
            throw new ObjectOptimisticLockingFailureException(Employer.class, employerId);
        }
        return employer;
    }

    private Employer findEmployer(UUID employerId) {
        return employerRepository.findById(employerId).orElseThrow(EmployerProfileNotFoundException::new);
    }

    private static VerificationRequestSummary toSummary(Employer employer) {
        return new VerificationRequestSummary(employer.getId(), employer.getCompanyName(), employer.getNip(), employer.getEmail(),
                employer.getRegistryResult(), employer.getRegistryName(), employer.getVerificationRequestedAt());
    }

    private VerificationRequestDetails toDetails(Employer employer) {
        return new VerificationRequestDetails(
                employer.getId(),
                employer.getFirstName(),
                employer.getLastName(),
                employer.getEmail(),
                employer.getPhoneNumber(),
                employer.getCompanyName(),
                employer.getCompanyDescription(),
                employer.getWebsite(),
                employer.getCityId() == null ? null : employerProfileMapper.cityOf(employer.getCityId()),
                employer.getNip(),
                employer.getVerificationStatus(),
                employer.getRegistryResult(),
                employer.getRegistryName(),
                employer.getRegistryVatStatus(),
                employer.getRegistryAddress(),
                employer.getRegistryCheckedAt(),
                emailDomainMatchesWebsite(employer.getEmail(), employer.getWebsite()),
                employer.getNip() == null ? List.of() : employerRepository.findByNipAndIdNot(employer.getNip(), employer.getId()).stream()
                        .map(other -> new OtherAccountWithSameNip(other.getId(), other.getEmail(), other.getCompanyName(),
                                other.getVerificationStatus()))
                        .toList(),
                employer.getRejectionReason(),
                employer.getVerificationRequestedAt(),
                employer.getVerificationDecidedAt(),
                employer.getVersion());
    }

    static boolean emailDomainMatchesWebsite(String email, String website) {
        if (email == null || website == null || !email.contains("@")) {
            return false;
        }
        String host;
        try {
            host = URI.create(website).getHost();
        } catch (IllegalArgumentException malformed) {
            return false;
        }
        if (host == null) {
            return false;
        }
        String websiteDomain = withoutWww(host.toLowerCase(Locale.ROOT));
        String emailDomain = withoutWww(email.substring(email.lastIndexOf('@') + 1).toLowerCase(Locale.ROOT));
        return emailDomain.equals(websiteDomain) || emailDomain.endsWith("." + websiteDomain);
    }

    private static String withoutWww(String domain) {
        return domain.startsWith(WWW_PREFIX) ? domain.substring(WWW_PREFIX.length()) : domain;
    }
}
