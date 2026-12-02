package com.candidate_manager.meeting.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MeetingProposalRepository extends JpaRepository<MeetingProposal, UUID> {

    Optional<MeetingProposal> findByMatchId(UUID matchId);

    boolean existsByMatchId(UUID matchId);
}
