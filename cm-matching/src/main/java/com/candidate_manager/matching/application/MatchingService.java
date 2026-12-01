package com.candidate_manager.matching.application;

import com.candidate_manager.matching.infrastructure.CandidateMatchRepository;
import com.candidate_manager.matching.infrastructure.MatchingLock;
import com.candidate_manager.matching.infrastructure.MatchingProjectionRepository;
import com.candidate_manager.shared.event.CandidateProfileChangedEvent;
import com.candidate_manager.shared.event.HiringRequestClosedEvent;
import com.candidate_manager.shared.event.HiringRequestPublishedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

@Slf4j
@Service
@RequiredArgsConstructor
public class MatchingService {

    private final MatchingLock matchingLock;
    private final MatchingProjectionRepository projectionRepository;
    private final CandidateMatchRepository candidateMatchRepository;
    private final MatchingProperties matchingProperties;
    private final Clock businessClock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void onCandidateProfileChanged(CandidateProfileChangedEvent profile) {
        matchingLock.acquireForCurrentTransaction();
        if (!projectionRepository.saveCandidateIfNewer(profile, Instant.now())) {
            log.info("Ignored outdated version {} of candidate profile {}", profile.profileVersion(), profile.candidateId());
            return;
        }
        int matches = candidateMatchRepository.matchRequestsToCandidate(profile.candidateId(),
                matchingProperties.skillThresholdPercent(), LocalDate.now(businessClock), Instant.now());
        log.info("Matched candidate {} to {} new hiring requests", profile.candidateId(), matches);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onHiringRequestPublished(HiringRequestPublishedEvent event) {
        matchingLock.acquireForCurrentTransaction();
        if (!projectionRepository.savePublishedRequest(event.criteria())) {
            log.info("Hiring request {} is already known to matching", event.criteria().hiringRequestId());
            return;
        }
        int matches = candidateMatchRepository.matchCandidatesToRequest(event.criteria().hiringRequestId(),
                matchingProperties.skillThresholdPercent(), LocalDate.now(businessClock), Instant.now());
        log.info("Matched hiring request {} to {} candidates", event.criteria().hiringRequestId(), matches);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onHiringRequestClosed(HiringRequestClosedEvent event) {
        matchingLock.acquireForCurrentTransaction();
        projectionRepository.saveClosedRequest(event.criteria());
        log.info("Hiring request {} closed for matching", event.criteria().hiringRequestId());
    }
}
