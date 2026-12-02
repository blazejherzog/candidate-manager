package com.candidate_manager.employer.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployerRepository extends JpaRepository<Employer, UUID> {

    Optional<Employer> findByUserId(UUID userId);

    Page<Employer> findByVerificationStatus(VerificationStatus verificationStatus, Pageable pageable);

    List<Employer> findByNipAndIdNot(String nip, UUID id);
}
