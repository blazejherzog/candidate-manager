package com.candidate_manager.hiring.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.UUID;

public interface HiringRequestRepository extends JpaRepository<HiringRequest, UUID> {

    Page<HiringRequest> findByRecruiterUserId(UUID recruiterUserId, Pageable pageable);

    Page<HiringRequest> findByRecruiterUserIdAndStatus(UUID recruiterUserId, HiringRequestStatus status, Pageable pageable);

    Page<HiringRequest> findByRecruiterUserIdAndStatusAndOpenUntilGreaterThanEqual(
            UUID recruiterUserId, HiringRequestStatus status, LocalDate today, Pageable pageable);

    Page<HiringRequest> findByRecruiterUserIdAndStatusAndOpenUntilLessThan(
            UUID recruiterUserId, HiringRequestStatus status, LocalDate today, Pageable pageable);
}
